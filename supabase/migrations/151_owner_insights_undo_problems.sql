-- 151: tools for running Porch.
-- 1. Who uses Porch, as totals (owner only): gender if people say it, age group, country and city, app, language, what gets used.
-- 2. Undo from the audit log (owner only). What staff remove is kept 30 days, so a post or comment can come back.
-- 3. What each staff member did, with numbers (owner only).
-- 4. "Report a problem" with screenshots, in a private place.
-- Safe to run more than once.
begin;

-- ------------------------------------------------------------------ 1. facts about an account, only for totals
create table if not exists public.person_facts (
  owner_id   uuid primary key references auth.users (id) on delete cascade,
  gender     text check (gender in ('female', 'male', 'private')),
  country    text check (country ~ '^[A-Z]{2}$'),
  region     text not null default '' check (char_length(region) <= 60),
  city       text not null default '' check (char_length(city) <= 60),
  app        text not null default '' check (char_length(app) <= 30),
  system     text not null default '' check (char_length(system) <= 30),
  language   text not null default '' check (char_length(language) <= 12),
  updated_at timestamptz not null default now()
);
alter table public.person_facts enable row level security;
drop policy if exists "people read their own facts" on public.person_facts;
create policy "people read their own facts" on public.person_facts for select to authenticated using (owner_id = auth.uid());
revoke all on public.person_facts from anon, authenticated;
grant select on public.person_facts to authenticated;   -- written only by the two functions below

create or replace function public.set_my_gender(p_gender text)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then raise exception 'not_allowed'; end if;
  if p_gender is not null and p_gender not in ('female', 'male', 'private') then raise exception 'bad_choice'; end if;
  insert into public.person_facts (owner_id, gender) values (auth.uid(), p_gender)
  on conflict (owner_id) do update set gender = excluded.gender, updated_at = now();
end;
$$;

-- The app says this about once a day. The place is a guess from the internet connection (country and city), never GPS and never the address.
create or replace function public.set_my_facts(p_country text, p_region text, p_city text, p_app text, p_system text, p_language text)
returns void language plpgsql security definer set search_path = '' as $$
declare v_country text := case when p_country ~ '^[A-Z]{2}$' and p_country not in ('XX', 'T1') then p_country end;
begin
  if auth.uid() is null then raise exception 'not_allowed'; end if;
  insert into public.person_facts (owner_id, country, region, city, app, system, language)
  values (auth.uid(), v_country, left(coalesce(p_region, ''), 60), left(coalesce(p_city, ''), 60), left(coalesce(p_app, ''), 30), left(coalesce(p_system, ''), 30), left(coalesce(p_language, ''), 12))
  on conflict (owner_id) do update set
    region = case when excluded.country is null then person_facts.region else excluded.region end,
    city = case when excluded.country is null then person_facts.city else excluded.city end,
    country = coalesce(excluded.country, person_facts.country),
    app = excluded.app, system = excluded.system, language = excluded.language, updated_at = now();
end;
$$;
revoke all on function public.set_my_gender(text), public.set_my_facts(text, text, text, text, text, text) from public, anon;
grant execute on function public.set_my_gender(text), public.set_my_facts(text, text, text, text, text, text) to authenticated;

-- [{"name": ..., "n": ...}], biggest first
create or replace function porch_private.counted(p text[])
returns jsonb language sql immutable set search_path = '' as $$
  select coalesce(jsonb_agg(jsonb_build_object('name', x, 'n', n) order by n desc, x), '[]'::jsonb)
    from (select x, count(*) n from unnest(p) x where x is not null group by x order by count(*) desc, x limit 30) c;
$$;
revoke all on function porch_private.counted(text[]) from public, anon, authenticated;

create or replace function public.owner_insights()
returns jsonb language plpgsql stable security definer set search_path = public as $$
declare r jsonb; v_uses jsonb;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  with who as (   -- one line per person, not per profile
    select distinct on (o.owner_id) o.owner_id, u.created_at, d.birthday, f.gender, f.country, f.region, f.city, f.app, f.system, f.language,
           coalesce((select max(t.day) from public.app_time t join public.profile_owners x on x.profile_id = t.profile_id where x.owner_id = o.owner_id), date '2000-01-01') as last_day
      from public.profile_owners o
      join public.profiles p on p.id = o.profile_id and not p.is_bot and not p.is_page
      join auth.users u on u.id = o.owner_id
      left join public.profile_details d on d.profile_id = o.profile_id
      left join public.person_facts f on f.owner_id = o.owner_id
     order by o.owner_id, o.is_main desc
  )
  select jsonb_build_object(
    'people', count(*),
    'gender', porch_private.counted(array_agg(coalesce(gender, 'unknown'))),
    'ages', porch_private.counted(array_agg(case
        when birthday is null then 'unknown'
        when birthday > current_date - interval '18 years' then 'under 18'
        when birthday > current_date - interval '25 years' then '18-24'
        when birthday > current_date - interval '35 years' then '25-34'
        when birthday > current_date - interval '45 years' then '35-44'
        when birthday > current_date - interval '55 years' then '45-54'
        else '55+' end)),
    'countries', porch_private.counted(array_agg(coalesce(country, 'unknown'))),
    'cities', porch_private.counted(array_agg(case when city <> '' then city || ', ' || country end)),
    'regions', porch_private.counted(array_agg(case when region <> '' then region || ', ' || country end)),
    'apps', porch_private.counted(array_agg(coalesce(nullif(app, ''), 'unknown'))),
    'systems', porch_private.counted(array_agg(nullif(system, ''))),
    'languages', porch_private.counted(array_agg(nullif(language, ''))),
    'active', jsonb_build_object('day', count(*) filter (where last_day >= current_date), 'week', count(*) filter (where last_day > current_date - 7),
                                 'month', count(*) filter (where last_day > current_date - 30), 'away', count(*) filter (where last_day <= current_date - 30)),
    -- of the people who joined 8 to 37 days ago, how many still came in the last 7 days
    'stay', jsonb_build_object('joined', count(*) filter (where created_at::date between current_date - 37 and current_date - 8),
                               'here', count(*) filter (where created_at::date between current_date - 37 and current_date - 8 and last_day > current_date - 7))
  ) into r from who;

  -- how many different people used each thing in the last 7 days
  select jsonb_agg(jsonb_build_object('name', name, 'n', n) order by n desc, name) into v_uses from (
    select 'Posts' as name, count(distinct author_id) as n from public.posts where created_at > now() - interval '7 days'
    union all select 'Comments', count(distinct author_id) from public.comments where created_at > now() - interval '7 days'
    union all select 'Reactions', count(distinct user_id) from public.likes where created_at > now() - interval '7 days'
    union all select 'Messages', count(distinct sender_id) from public.messages where created_at > now() - interval '7 days'
    union all select 'Stories (today)', count(distinct profile_id) from public.stories where created_at > now() - interval '24 hours'
    union all select 'Coins', count(distinct profile_id) from public.coin_ledger where created_at > now() - interval '7 days'
    union all select 'Games', count(distinct x) from (select unnest(array[x_id, o_id]) x from public.game_matches where updated_at > now() - interval '7 days'
                union all select unnest(players) from public.ludo_games where updated_at > now() - interval '7 days') g) u;

  return r || jsonb_build_object('uses', v_uses,
    -- people new each week, the last 8 weeks (oldest first)
    'weeks', (select jsonb_agg(jsonb_build_object('week', w::date, 'n', (select count(*) from auth.users u where u.created_at >= w and u.created_at < w + interval '7 days')) order by w)
                from generate_series(date_trunc('week', now()) - interval '7 weeks', date_trunc('week', now()), interval '7 days') w),
    -- posts, comments and messages by hour of the day in Bangladesh, the last 14 days
    'hours', (select jsonb_agg(coalesce(c.n, 0) order by h) from generate_series(0, 23) h left join (
                select extract(hour from created_at at time zone 'Asia/Dhaka')::int as k, count(*) as n from (
                  select created_at from public.posts where created_at > now() - interval '14 days'
                  union all select created_at from public.comments where created_at > now() - interval '14 days'
                  union all select created_at from public.messages where created_at > now() - interval '14 days') a group by 1) c on c.k = h));
end;
$$;
revoke all on function public.owner_insights() from public, anon;
grant execute on function public.owner_insights() to authenticated;

-- ------------------------------------------------------------------ 2. undo from the audit log
alter table public.audit_log add column if not exists undone_at timestamptz;
alter table public.audit_log add column if not exists undone_by uuid references public.profiles (id) on delete set null;
create index if not exists audit_log_actor_idx on public.audit_log (actor_id, id desc);

-- What staff removed, for 30 days. Nobody reads it; only the undo uses it.
create table if not exists porch_private.removed_content (
  kind       text not null check (kind in ('post', 'comment')),
  content_id bigint not null,
  author_id  uuid not null references public.profiles (id) on delete cascade,
  content    jsonb not null,
  removed_at timestamptz not null default now(),
  primary key (kind, content_id)
);
revoke all on porch_private.removed_content from public, anon, authenticated;

create or replace function porch_private.keep_removed(p_kind text, p_id bigint)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if p_kind = 'post' then
    insert into porch_private.removed_content (kind, content_id, author_id, content) select 'post', id, author_id, to_jsonb(p) from public.posts p where id = p_id
    on conflict (kind, content_id) do update set content = excluded.content, removed_at = now();
  else
    insert into porch_private.removed_content (kind, content_id, author_id, content) select 'comment', id, author_id, to_jsonb(c) from public.comments c where id = p_id
    on conflict (kind, content_id) do update set content = excluded.content, removed_at = now();
  end if;
end;
$$;

create or replace function porch_private.bring_back(p_kind text, p_id bigint)
returns void language plpgsql security definer set search_path = '' as $$
declare v jsonb; v_names text; v_table text := case p_kind when 'post' then 'posts' else 'comments' end;
begin
  delete from porch_private.removed_content where kind = p_kind and content_id = p_id returning content into v;
  if v is null then raise exception 'undo_gone'; end if;
  if p_kind = 'post' then
    if v ->> 'quote_of' is not null and not exists (select 1 from public.posts where id = (v ->> 'quote_of')::bigint) then v := v || '{"quote_of": null}'; end if;
    if v ->> 'community_id' is not null and not exists (select 1 from public.communities where id = (v ->> 'community_id')::uuid) then raise exception 'undo_gone'; end if;
  else
    if not exists (select 1 from public.posts where id = (v ->> 'post_id')::bigint) then raise exception 'undo_gone'; end if;
    if v ->> 'reply_to' is not null and not exists (select 1 from public.comments where id = (v ->> 'reply_to')::bigint) then v := v || '{"reply_to": null}'; end if;
  end if;
  select string_agg(quote_ident(attname), ', ' order by attnum) into v_names from pg_catalog.pg_attribute
   where attrelid = ('public.' || v_table)::regclass and attnum > 0 and not attisdropped and attgenerated = '';
  execute format('insert into public.%I (%s) overriding system value select %s from jsonb_populate_record(null::public.%I, $1)', v_table, v_names, v_names, v_table) using v;
end;
$$;

-- the clock job that already runs every night clears these too
create or replace function porch_private.tidy_daily()
returns void language sql security definer set search_path = '' as $$
  delete from public.app_time where day < current_date - 90;
  delete from porch_private.removed_content where removed_at < now() - interval '30 days';
$$;
revoke all on function porch_private.keep_removed(text, bigint), porch_private.bring_back(text, bigint), porch_private.tidy_daily() from public, anon, authenticated;
do $$ begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-old-app-time', '20 21 * * *', 'select porch_private.tidy_daily()');
  end if;
end $$;

-- The staff functions keep a copy before removing, and write down how it was before, so the undo knows.
do $do$
declare f regprocedure; d text; n text; e record;
begin
  for e in select * from (values
    ('public.mod_remove_post(bigint,text)', 'delete from public.posts where id = p_post;', 'perform porch_private.keep_removed(''post'', p_post); delete from public.posts where id = p_post;'),
    ('public.mod_remove_comment(bigint,text)', 'delete from public.comments where id = p_comment;', 'perform porch_private.keep_removed(''comment'', p_comment); delete from public.comments where id = p_comment;'),
    ('public.resolve_report(bigint,text,text)', 'delete from public.posts where id = r.post_id;', 'perform porch_private.keep_removed(''post'', r.post_id); delete from public.posts where id = r.post_id;'),
    ('public.resolve_report(bigint,text,text)', 'delete from public.comments where id = r.comment_id;', 'perform porch_private.keep_removed(''comment'', r.comment_id); delete from public.comments where id = r.comment_id;'),
    ('public.unban_profile_owner(uuid)', 'jsonb_build_object(''was_suspension'', v_until is not null)', 'jsonb_build_object(''was_suspension'', v_until is not null, ''until'', v_until, ''was_for'', v_why)'),
    ('public.unban_profile_owner(uuid)', 'v_found boolean;', 'v_found boolean; v_why text := (select b.reason from public.banned_accounts b where b.owner_id = public.owner_of(p_profile));'),
    ('public.set_restrictions(uuid,boolean,boolean,boolean,integer,text)', '''reason'', p_reason)', '''reason'', p_reason, ''before'', v_before)'),
    ('public.set_restrictions(uuid,boolean,boolean,boolean,integer,text)', E'\nbegin', E'\ndeclare v_before jsonb := (select jsonb_build_object(''messages'', no_messages, ''comments'', no_comments, ''posts'', no_posts, ''until'', until) from public.restrictions where profile_id = p_profile);\nbegin'),
    ('public.set_staff_powers(uuid,text[])', '''taken'', v_without)', '''taken'', v_without, ''before'', porch_private.staff_powers(s.role, s.extra, s.without))'),
    ('public.set_post_boost(bigint,real)', '''boost'', p_boost)', '''boost'', p_boost, ''before'', v_before)'),
    ('public.set_post_boost(bigint,real)', E'\nbegin', E'\ndeclare v_before real := (select boost from public.posts where id = p_post);\nbegin'),
    ('public.set_profile_reach(uuid,real)', '''reach'', p_reach)', '''reach'', p_reach, ''before'', v_before)'),
    ('public.set_profile_reach(uuid,real)', E'\nbegin', E'\ndeclare v_before real := (select reach from public.profiles where id = p_profile);\nbegin')
  ) x(fn, was, now) loop
    f := e.fn::regprocedure; d := pg_get_functiondef(f);
    if strpos(d, e.now) > 0 then continue; end if;   -- done before
    n := replace(d, e.was, e.now);
    if n = d then raise exception 'migration 151: % looks different', f; end if;
    execute n;
  end loop;
end $do$;

-- Can this line be undone? The app shows the button only for these.
create or replace function public.owner_undo(p_id bigint)
returns void language plpgsql security definer set search_path = public as $$
declare a public.audit_log; d jsonb; b jsonb; v_changed boolean := false; v_left int;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  select * into a from public.audit_log where id = p_id for update;
  if a.id is null or a.result <> 'ok' then raise exception 'undo_no'; end if;
  if a.undone_at is not null then raise exception 'undo_done'; end if;
  d := a.details; b := case when jsonb_typeof(d -> 'before') = 'object' then d -> 'before' end;
  if a.target_profile is null and a.action <> 'rule.set' then raise exception 'undo_gone'; end if;

  case a.action
  when 'user.suspended', 'user.banned' then
    if not exists (select 1 from public.banned_accounts where owner_id = public.owner_of(a.target_profile)) then raise exception 'undo_changed'; end if;
    perform public.unban_profile_owner(a.target_profile);
  when 'user.unbanned' then
    if not d ? 'was_for' then raise exception 'undo_old'; end if;
    if exists (select 1 from public.banned_accounts where owner_id = public.owner_of(a.target_profile)) then raise exception 'undo_changed'; end if;
    if d ->> 'until' is null then perform public.ban_profile_owner(a.target_profile, d ->> 'was_for');
    else
      v_left := ceil(extract(epoch from (d ->> 'until')::timestamptz - now()) / 86400);
      if v_left < 1 then raise exception 'undo_over'; end if;
      perform public.suspend_profile_owner(a.target_profile, d ->> 'was_for', least(v_left, 30));
      update public.banned_accounts set until = (d ->> 'until')::timestamptz where owner_id = public.owner_of(a.target_profile);
    end if;
  when 'user.restrict' then
    if b is not null and (b ->> 'until' is null or (b ->> 'until')::timestamptz > now()) then
      perform public.set_restrictions(a.target_profile, (b ->> 'messages')::boolean, (b ->> 'comments')::boolean, (b ->> 'posts')::boolean,
        case when b ->> 'until' is null then null else greatest(1, ceil(extract(epoch from (b ->> 'until')::timestamptz - now()) / 86400)::int) end, '');
    else perform public.set_restrictions(a.target_profile, false, false, false, null, ''); end if;
  when 'verification.set' then
    if (select verified from public.profiles where id = a.target_profile) is distinct from d ->> 'to' then raise exception 'undo_changed'; end if;
    perform public.set_verified(a.target_profile, d ->> 'from');
  when 'staff.role_changed' then
    if public.staff_role_of(a.target_profile) is distinct from d ->> 'to' then raise exception 'undo_changed'; end if;
    perform public.set_staff_role(a.target_profile, d ->> 'from');
  when 'staff.powers_changed' then
    if jsonb_typeof(d -> 'before') is distinct from 'array' then raise exception 'undo_old'; end if;
    if public.staff_role_of(a.target_profile) is distinct from d ->> 'role' then raise exception 'undo_changed'; end if;
    perform public.set_staff_powers(a.target_profile, array(select jsonb_array_elements_text(d -> 'before')));
  when 'coins.given' then perform public.owner_give_coins(a.target_profile, -(d ->> 'amount')::bigint, '', gen_random_uuid());
  when 'coins.taken' then perform public.owner_give_coins(a.target_profile, (d ->> 'amount')::bigint, '', gen_random_uuid());
  when 'badge.give' then perform public.give_badge(a.target_profile, d ->> 'key', false);
  when 'badge.take' then perform public.give_badge(a.target_profile, d ->> 'key', true);
  when 'rule.set' then
    if public.rule(d ->> 'rule') is distinct from (d ->> 'to')::int then raise exception 'undo_changed'; end if;
    perform public.admin_set_rule(d ->> 'rule', (d ->> 'from')::int);
  when 'post.boost' then
    if d ->> 'before' is null then raise exception 'undo_old'; end if;
    if not exists (select 1 from public.posts where id = (d ->> 'post')::bigint) then raise exception 'undo_gone'; end if;
    perform public.set_post_boost((d ->> 'post')::bigint, (d ->> 'before')::real);
  when 'profile.reach' then
    if d ->> 'before' is null then raise exception 'undo_old'; end if;
    perform public.set_profile_reach(a.target_profile, (d ->> 'before')::real);
  when 'content.post_removed' then perform porch_private.bring_back('post', (d ->> 'post_id')::bigint); v_changed := true;
  when 'content.comment_removed' then perform porch_private.bring_back('comment', (d ->> 'comment_id')::bigint); v_changed := true;
  when 'report.remove' then
    if d ->> 'post_id' is not null then perform porch_private.bring_back('post', (d ->> 'post_id')::bigint);
    elsif d ->> 'comment_id' is not null then perform porch_private.bring_back('comment', (d ->> 'comment_id')::bigint);
    else raise exception 'undo_no'; end if;
    v_changed := true;
  else raise exception 'undo_no';
  end case;

  if v_changed then
    perform public.give_notice(a.target_profile, 'message', 'We put it back',
      'We looked again at what we removed and put your ' || case when d ->> 'post_id' is not null then 'post' else 'comment' end || ' back. Sorry for the trouble.');
  end if;
  update public.audit_log set undone_at = now(), undone_by = public.me() where id = p_id;
end;
$$;
revoke all on function public.owner_undo(bigint) from public, anon;
grant execute on function public.owner_undo(bigint) to authenticated;

-- What a message sent as Porch said (the log has only its title).
create or replace function public.owner_notice_text(p_notice bigint)
returns text language plpgsql stable security definer set search_path = '' as $$
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  return (select body from public.notices where id = p_notice and sent_by is not null);
end;
$$;
revoke all on function public.owner_notice_text(bigint) from public, anon;
grant execute on function public.owner_notice_text(bigint) to authenticated;

-- ------------------------------------------------------------------ 3. what each staff member did
create or replace function public.owner_staff_work(p_days int default 30)
returns jsonb language plpgsql stable security definer set search_path = public as $$
declare v_from timestamptz := now() - make_interval(days => least(greatest(coalesce(p_days, 30), 1), 365));
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return (select coalesce(jsonb_agg(to_jsonb(s) order by s.total desc, s.name), '[]'::jsonb) from (
    select w.actor_id, p.id as profile_id, p.username, p.display_name as name, p.avatar_url as avatar, r.role,
           coalesce(l.total, 0) as total, coalesce(l.undone, 0) as undone, coalesce(l.days, 0) as days, l.last_at,
           coalesce(l.actions, '[]'::jsonb) as actions,
           coalesce((select sum(t.seconds) from public.app_time t join public.profile_owners x on x.profile_id = t.profile_id where x.owner_id = w.actor_id and t.day >= v_from::date), 0)::int as seconds
      from (select owner_id as actor_id from public.staff_roles union select actor_id from public.audit_log where actor_id is not null and created_at > v_from) w
      left join public.staff_roles r on r.owner_id = w.actor_id
      join lateral (select x.* from public.profile_owners o join public.profiles x on x.id = o.profile_id where o.owner_id = w.actor_id order by o.is_main desc limit 1) p on true
      left join lateral (
        select sum(n)::int as total, sum(u)::int as undone, max(last_at) as last_at, jsonb_agg(jsonb_build_object('name', action, 'n', n) order by n desc) as actions,
               (select count(distinct a2.created_at::date) from public.audit_log a2 where a2.actor_id = w.actor_id and a2.created_at > v_from) as days
          from (select a.action, count(*) as n, count(a.undone_at) as u, max(a.created_at) as last_at from public.audit_log a
                 where a.actor_id = w.actor_id and a.created_at > v_from group by a.action) g) l on true
     where r.role is not null or l.total > 0) s);
end;
$$;
revoke all on function public.owner_staff_work(int) from public, anon;
grant execute on function public.owner_staff_work(int) to authenticated;

-- ------------------------------------------------------------------ 4. report a problem
create table if not exists public.problem_reports (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null references public.profiles (id) on delete cascade,
  kind        text not null check (kind in ('problem', 'idea', 'other')),
  body        text not null check (char_length(trim(body)) between 5 and 2000),
  device      text not null default '' check (char_length(device) <= 160),
  files       text[] not null default '{}' check (cardinality(files) <= 4),
  status      text not null default 'new' check (status in ('new', 'doing', 'done')),
  answer      text not null default '' check (char_length(answer) <= 1000),
  handled_by  uuid references public.profiles (id) on delete set null,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now()
);
create index if not exists problem_reports_profile_idx on public.problem_reports (profile_id, id desc);
create index if not exists problem_reports_status_idx on public.problem_reports (status, id desc);
create index if not exists problem_reports_handled_idx on public.problem_reports (handled_by);
alter table public.problem_reports enable row level security;
revoke all on public.problem_reports from anon, authenticated;   -- written only through the functions below
-- your own, for "Download my data"; not who on the team answered
drop policy if exists "people read their own problem reports" on public.problem_reports;
create policy "people read their own problem reports" on public.problem_reports for select to authenticated using (profile_id in (select public.my_profile_ids()));
grant select (id, profile_id, kind, body, device, status, answer, created_at) on public.problem_reports to authenticated;

-- A power of its own: the owner, admins and support have it, the owner can give it to others.
do $do$
declare d text; n text;
begin
  d := pg_get_functiondef('public.role_permissions(text)'::regprocedure);
  if strpos(d, 'problems.handle') = 0 then
    n := replace(d, '''badges.manage'', ''announce.send'', ''notice.send'']
    when ''admin''', '''badges.manage'', ''announce.send'', ''notice.send'', ''problems.handle'']
    when ''admin''');
    if n = d then raise exception 'migration 151: role_permissions looks different (owner)'; end if;
    d := n; n := replace(d, '''announce.send'', ''notice.send'']
    when ''safety''', '''announce.send'', ''notice.send'', ''problems.handle'']
    when ''safety''');
    if n = d then raise exception 'migration 151: role_permissions looks different (admin)'; end if;
    d := n; n := replace(d, 'when ''support'' then array[''stats.view'', ''users.view'', ''roles.view'', ''reports.view'']', 'when ''support'' then array[''stats.view'', ''users.view'', ''roles.view'', ''reports.view'', ''problems.handle'']');
    if n = d then raise exception 'migration 151: role_permissions looks different (support)'; end if;
    execute n;
  end if;
  d := pg_get_functiondef('porch_private.powers_to_give()'::regprocedure);
  if strpos(d, 'problems.handle') = 0 then
    n := replace(d, '''notice.send'']', '''notice.send'', ''problems.handle'']');
    if n = d then raise exception 'migration 151: powers_to_give looks different'; end if;
    execute n;
  end if;
end $do$;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('problem-photos', 'problem-photos', false, 6291456, array['image/jpeg'])
on conflict (id) do update set public = false, file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;

create or replace function public.problem_upload_ok(p_name text)
returns boolean language sql stable security definer set search_path = '' as $$
  select public.me() is not null and p_name ~ ('^' || public.me()::text || '/[0-9a-f-]{36}\.jpg$')
     and (select count(*) from storage.objects o where o.bucket_id = 'problem-photos' and o.name like public.me()::text || '/%' and o.created_at > now() - interval '1 day') < 12;
$$;
revoke all on function public.problem_upload_ok(text) from public, anon;
grant execute on function public.problem_upload_ok(text) to authenticated;
drop policy if exists "send problem photos" on storage.objects;
create policy "send problem photos" on storage.objects for insert to authenticated with check (bucket_id = 'problem-photos' and public.problem_upload_ok(name));
drop policy if exists "see problem photos" on storage.objects;
create policy "see problem photos" on storage.objects for select to authenticated using (bucket_id = 'problem-photos' and (public.owns_folder(name) or public.has_perm('problems.handle')));
drop policy if exists "delete problem photos" on storage.objects;
create policy "delete problem photos" on storage.objects for delete to authenticated using (bucket_id = 'problem-photos' and (public.owns_folder(name) or public.has_perm('problems.handle')));

create or replace function public.send_problem(p_kind text, p_body text, p_device text, p_files text[] default '{}')
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_id bigint; v_me uuid := public.me();
begin
  if v_me is null then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_body, ''))) not between 5 and 2000 then raise exception 'bad_problem'; end if;
  if (select count(*) from public.problem_reports where profile_id in (select public.my_profile_ids()) and created_at > now() - interval '1 day') >= 5 then raise exception 'problem_enough'; end if;
  if exists (select 1 from unnest(coalesce(p_files, '{}')) f where f is null or f !~ ('^' || v_me::text || '/')
      or not exists (select 1 from storage.objects o where o.bucket_id = 'problem-photos' and o.name = f)) then raise exception 'bad_problem'; end if;
  insert into public.problem_reports (profile_id, kind, body, device, files) values (v_me, p_kind, trim(p_body), left(coalesce(p_device, ''), 160), coalesce(p_files, '{}')) returning id into v_id;
  return v_id;
end;
$$;

create or replace function public.my_problems()
returns table (id bigint, kind text, body text, status text, answer text, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select r.id, r.kind, r.body, r.status, r.answer, r.created_at from public.problem_reports r where r.profile_id = public.me() order by r.id desc limit 20;
$$;

create or replace function public.staff_problems(p_done boolean default false, p_before bigint default null)
returns table (id bigint, kind text, body text, device text, files text[], status text, answer text, created_at timestamptz,
               profile_id uuid, username text, name text, avatar text, handled_by text)
language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.has_perm('problems.handle') then raise exception 'not_allowed'; end if;
  return query select r.id, r.kind, r.body, r.device, r.files, r.status, r.answer, r.created_at, p.id, p.username, p.display_name, p.avatar_url, h.username
    from public.problem_reports r join public.profiles p on p.id = r.profile_id left join public.profiles h on h.id = r.handled_by
   where (r.status = 'done') = p_done and (p_before is null or r.id < p_before) order by r.id desc limit 40;
end;
$$;

create or replace function public.handle_problem(p_id bigint, p_status text, p_answer text default '')
returns void language plpgsql security definer set search_path = '' as $$
declare r public.problem_reports; v_answer text := trim(coalesce(p_answer, ''));
begin
  if not public.has_perm('problems.handle') then raise exception 'not_allowed'; end if;
  if p_status is null or p_status not in ('new', 'doing', 'done') or char_length(v_answer) > 1000 then raise exception 'bad_choice'; end if;
  select * into r from public.problem_reports where id = p_id for update;
  if r.id is null then raise exception 'not found'; end if;
  update public.problem_reports set status = p_status, answer = case when v_answer <> '' then v_answer else answer end, handled_by = public.me(), updated_at = now() where id = p_id;
  if v_answer <> '' then
    perform public.give_notice(r.profile_id, 'message', 'About what you told us', v_answer || E'\n\nYou wrote: "' || left(r.body, 200) || case when char_length(r.body) > 200 then '…' else '' end || '"');
  end if;
  perform public.audit('problem.' || p_status, r.profile_id, jsonb_build_object('problem_id', p_id, 'answer', left(v_answer, 300)));
end;
$$;

-- The app deletes the pictures first; the database checks that they are gone.
create or replace function public.delete_problem(p_id bigint)
returns void language plpgsql security definer set search_path = '' as $$
declare r public.problem_reports;
begin
  select * into r from public.problem_reports where id = p_id for update;
  if r.id is null then return; end if;
  if not public.has_perm('problems.handle') then raise exception 'not_allowed'; end if;
  if exists (select 1 from storage.objects o where o.bucket_id = 'problem-photos' and o.name = any (r.files)) then raise exception 'problem_photos_left'; end if;
  delete from public.problem_reports where id = p_id;
  perform public.audit('problem.deleted', r.profile_id, jsonb_build_object('problem_id', p_id));
end;
$$;
revoke all on function public.send_problem(text, text, text, text[]), public.my_problems(), public.staff_problems(boolean, bigint), public.handle_problem(bigint, text, text), public.delete_problem(bigint) from public, anon;
grant execute on function public.send_problem(text, text, text, text[]), public.my_problems(), public.staff_problems(boolean, bigint), public.handle_problem(bigint, text, text), public.delete_problem(bigint) to authenticated;

notify pgrst, 'reload schema';
commit;
