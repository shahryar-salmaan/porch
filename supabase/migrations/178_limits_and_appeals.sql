-- 178: limiting one thing (messages, comments or posts) with a reason the person sees, and asking to look again.
--  1. limit_person: like set_restrictions, but the reason is told. What set_restrictions wrote was "for staff only": it stays so,
--     and only staff can read that table now. No posts also means no stories.
--  2. my_limits: what is limited for you, until when and why, a ban or suspension too, and your appeal about it.
--  3. Appeals: one for each decision. Those who may take that kind of decision answer it, never about themselves,
--     and never the one who decided it, unless that's the owner.
-- Only adds. Safe to run more than once.
begin;

alter table public.restrictions add column if not exists told text not null default '';
drop policy if exists "see own or as staff" on public.restrictions;
drop policy if exists "staff see limits" on public.restrictions;
create policy "staff see limits" on public.restrictions for select to authenticated using (public.has_perm('users.view'));
drop policy if exists "restricted: no stories" on public.stories;
create policy "restricted: no stories" on public.stories as restrictive for insert to authenticated with check (not public.is_restricted(profile_id, 'posts'));

create or replace function porch_private.limit_words(p_messages boolean, p_comments boolean, p_posts boolean)
returns text language sql immutable set search_path = '' as $$
  select array_to_string(w[1:cardinality(w) - 1], ', ') || case when cardinality(w) > 1 then ' or ' else '' end || w[cardinality(w)]
    from (select array_remove(array[case when p_messages then 'send messages' end, case when p_comments then 'comment' end, case when p_posts then 'post' end], null) w) x;
$$;
revoke all on function porch_private.limit_words(boolean, boolean, boolean) from public, anon, authenticated;

create or replace function public.limit_person(p_profile uuid, p_messages boolean, p_comments boolean, p_posts boolean, p_days int default null, p_reason text default '')
returns void language plpgsql security definer set search_path = '' as $$
declare v_before jsonb := (select jsonb_build_object('messages', no_messages, 'comments', no_comments, 'posts', no_posts, 'until', until) from public.restrictions where profile_id = p_profile);
  v_why text := left(trim(coalesce(p_reason, '')), 300); v_any boolean := coalesce(p_messages or p_comments or p_posts, false);
begin
  if not public.has_perm('users.restrict') or public.is_banned() then raise exception 'not_allowed'; end if;
  if public.owns(p_profile) then raise exception 'cannot_restrict_self'; end if;
  if public.staff_rank(public.staff_role_of(p_profile)) >= public.staff_rank(public.staff_role()) then raise exception 'not_allowed'; end if;
  if not exists (select 1 from public.profiles where id = p_profile) or p_days is not null and p_days not between 1 and 3650 then raise exception 'bad_choice'; end if;
  if v_any and v_why = '' and public.staff_role() <> 'owner' then raise exception 'reason_needed'; end if;
  if not v_any then
    delete from public.restrictions where profile_id = p_profile;
    if not found then return; end if;
    perform public.give_notice(p_profile, 'message', 'Restrictions lifted', 'Nothing is limited on your account any more.');
  else
    insert into public.restrictions (profile_id, no_messages, no_comments, no_posts, until, reason, told, set_by)
    values (p_profile, coalesce(p_messages, false), coalesce(p_comments, false), coalesce(p_posts, false), now() + make_interval(days => p_days), v_why, v_why, public.me())
    on conflict (profile_id) do update set no_messages = excluded.no_messages, no_comments = excluded.no_comments, no_posts = excluded.no_posts,
      until = excluded.until, reason = excluded.reason, told = excluded.told, set_by = excluded.set_by, created_at = now();
    perform public.give_notice(p_profile, 'message', 'Account restrictions',
      'You can''t ' || porch_private.limit_words(coalesce(p_messages, false), coalesce(p_comments, false), coalesce(p_posts, false))
      || case when p_days is null then ' for now.' when p_days = 1 then ' for 1 day.' else ' for ' || p_days || ' days.' end
      || case when v_why = '' then '' else E'\n\nWhy: ' || v_why end
      || E'\n\nEverything else works as usual. If you think this is a mistake, you can appeal: tap the line at the top of Home.');
  end if;
  perform public.audit('user.restrict', p_profile, jsonb_build_object('messages', coalesce(p_messages, false), 'comments', coalesce(p_comments, false),
    'posts', coalesce(p_posts, false), 'days', p_days, 'reason', v_why, 'before', v_before));
end $$;
revoke all on function public.limit_person(uuid, boolean, boolean, boolean, int, text) from public, anon;
grant execute on function public.limit_person(uuid, boolean, boolean, boolean, int, text) to authenticated;

-- the older way of setting it: what was told before belongs to the decision before
do $$
declare d text := replace(pg_get_functiondef('public.set_restrictions(uuid,boolean,boolean,boolean,integer,text)'::regprocedure), chr(13), '');
begin
  if d not like '%told%' then
    if position('reason = excluded.reason, set_by' in d) = 0 then raise exception 'migration 178: set_restrictions looks different'; end if;
    execute replace(d, 'reason = excluded.reason, set_by', 'reason = excluded.reason, told = '''', set_by');
  end if;
  d := replace(pg_get_functiondef('public.admin_overview()'::regprocedure), chr(13), '');
  if d not like '%open_appeals%' then
    if position('''pending_verification'',' in d) = 0 then raise exception 'migration 178: admin_overview looks different'; end if;
    execute replace(d, '''pending_verification'',', '''open_appeals'', (select count(*) from public.appeals where status = ''open'' and porch_private.may_answer_appeal(kind)),
    ''pending_verification'',');
  end if;
end $$;

-- ------------------------------------------------------------------ appeals
create table if not exists public.appeals (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null references public.profiles (id) on delete cascade,   -- the profile that was limited; for a ban the one that asks
  owner_id    uuid not null references auth.users (id) on delete cascade,
  kind        text not null check (kind in ('limit', 'suspension', 'ban')),
  decided     timestamptz not null,               -- when the decision was taken: one appeal for each
  about       jsonb not null default '{}'::jsonb,
  by_owner_id uuid,                               -- whose decision it was
  body        text not null check (char_length(body) between 10 and 1000),
  status      text not null default 'open' check (status in ('open', 'accepted', 'declined')),
  answer      text not null default '' check (char_length(answer) <= 1000),
  answered_by uuid references public.profiles (id) on delete set null,
  created_at  timestamptz not null default now(),
  answered_at timestamptz,
  unique (owner_id, kind, profile_id, decided)
);
create index if not exists appeals_status_idx on public.appeals (status, id desc);
create index if not exists appeals_profile_idx on public.appeals (profile_id);
create index if not exists appeals_answered_by_idx on public.appeals (answered_by);
alter table public.appeals enable row level security;
revoke all on public.appeals from public, anon, authenticated;   -- only through the functions below

create or replace function porch_private.may_answer_appeal(p_kind text)
returns boolean language sql stable security definer set search_path = '' as $$
  select case p_kind when 'limit' then public.has_perm('users.restrict') when 'suspension' then public.has_perm('users.suspend') or public.has_perm('users.ban')
    else public.has_perm('users.ban') end;
$$;
revoke all on function porch_private.may_answer_appeal(text) from public, anon, authenticated;

-- Everything that holds for your account now: [{kind, profile, messages, comments, posts, until, why, appeal: {body, status, answer, created_at}}]
create or replace function public.my_limits()
returns jsonb language sql stable security definer set search_path = '' as $$
  with now_on as (
    select case when b.until is null then 'ban' else 'suspension' end as kind, null::uuid as profile, false as messages, false as comments, false as posts, b.until, b.reason as why, b.created_at, 0 as place
      from public.banned_accounts b where b.owner_id = auth.uid() and (b.until is null or b.until > now())
    union all
    select 'limit', r.profile_id, r.no_messages, r.no_comments, r.no_posts, r.until, r.told, r.created_at, 1
      from public.restrictions r join public.profile_owners o on o.profile_id = r.profile_id
     where o.owner_id = auth.uid() and (r.until is null or r.until > now()) and (r.no_messages or r.no_comments or r.no_posts)
  )
  select coalesce(jsonb_agg(jsonb_build_object('kind', n.kind, 'profile', n.profile, 'messages', n.messages, 'comments', n.comments, 'posts', n.posts, 'until', n.until, 'why', n.why,
      'appeal', (select jsonb_build_object('body', a.body, 'status', a.status, 'answer', a.answer, 'created_at', a.created_at) from public.appeals a
                  where a.owner_id = auth.uid() and a.kind = n.kind and a.decided = n.created_at and (n.profile is null or a.profile_id = n.profile) limit 1))
    order by n.place, n.created_at), '[]'::jsonb) from now_on n;
$$;

-- p_profile: the limited one, from my_limits; null for a ban or suspension.
create or replace function public.send_appeal(p_profile uuid, p_body text)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := public.me(); v_body text := trim(coalesce(p_body, '')); b public.banned_accounts; r public.restrictions;
begin
  if auth.uid() is null or v_me is null then raise exception 'not_allowed'; end if;
  if char_length(v_body) not between 10 and 1000 then raise exception 'appeal_words'; end if;
  perform pg_advisory_xact_lock(hashtextextended('appeal:' || auth.uid(), 0));
  if p_profile is null then
    select * into b from public.banned_accounts where owner_id = auth.uid() and (until is null or until > now());
    if b.owner_id is null then raise exception 'appeal_over'; end if;
    if exists (select 1 from public.appeals where owner_id = auth.uid() and kind = case when b.until is null then 'ban' else 'suspension' end and decided = b.created_at) then raise exception 'appeal_sent'; end if;
    insert into public.appeals (profile_id, owner_id, kind, decided, about, by_owner_id, body)
    values (v_me, auth.uid(), case when b.until is null then 'ban' else 'suspension' end, b.created_at, jsonb_build_object('until', b.until, 'why', b.reason), b.created_by, v_body);
  else
    if not exists (select 1 from public.profile_owners where profile_id = p_profile and owner_id = auth.uid()) then raise exception 'not_allowed'; end if;
    select * into r from public.restrictions where profile_id = p_profile and (until is null or until > now());
    if r.profile_id is null then raise exception 'appeal_over'; end if;
    if exists (select 1 from public.appeals where profile_id = p_profile and kind = 'limit' and decided = r.created_at) then raise exception 'appeal_sent'; end if;
    insert into public.appeals (profile_id, owner_id, kind, decided, about, by_owner_id, body)
    values (p_profile, auth.uid(), 'limit', r.created_at, jsonb_build_object('messages', r.no_messages, 'comments', r.no_comments, 'posts', r.no_posts, 'until', r.until, 'why', r.reason),
      (select owner_id from public.profile_owners where profile_id = r.set_by), v_body);
  end if;
end $$;

create or replace function public.staff_appeals(p_done boolean default false, p_before bigint default null)
returns table (id bigint, kind text, about jsonb, body text, status text, answer text, created_at timestamptz, profile_id uuid, username text, name text, avatar text,
  answered_by text, can_answer boolean)
language plpgsql stable security definer set search_path = '' as $$
begin
  if public.is_banned() or not (public.has_perm('users.restrict') or public.has_perm('users.suspend') or public.has_perm('users.ban')) then raise exception 'not_allowed'; end if;
  return query select a.id, a.kind, a.about, a.body, a.status, a.answer, a.created_at, p.id, p.username, p.display_name, p.avatar_url, h.username,
      a.owner_id <> auth.uid() and (public.staff_role() = 'owner' or a.by_owner_id is distinct from auth.uid()
        and public.staff_rank((select s.role from public.staff_roles s where s.owner_id = a.owner_id)) < public.staff_rank(public.staff_role()))
    from public.appeals a join public.profiles p on p.id = a.profile_id left join public.profiles h on h.id = a.answered_by
   where (a.status <> 'open') = p_done and (p_before is null or a.id < p_before)
     and porch_private.may_answer_appeal(a.kind) order by a.id desc limit 40;
end $$;

create or replace function public.answer_appeal(p_id bigint, p_accept boolean, p_answer text default '')
returns void language plpgsql security definer set search_path = '' as $$
declare a public.appeals; v_answer text := trim(coalesce(p_answer, '')); r public.restrictions; v_lifted boolean := false;
begin
  select * into a from public.appeals where id = p_id for update;
  if a.id is null or public.is_banned() or not porch_private.may_answer_appeal(a.kind) or a.owner_id = auth.uid()
     or public.staff_role() <> 'owner' and public.staff_rank((select s.role from public.staff_roles s where s.owner_id = a.owner_id)) >= public.staff_rank(public.staff_role())
    then raise exception 'not_allowed'; end if;
  if public.staff_role() <> 'owner' and a.by_owner_id = auth.uid() then raise exception 'appeal_own'; end if;
  if a.status <> 'open' then raise exception 'appeal_done'; end if;
  if p_accept is null or char_length(v_answer) > 1000 then raise exception 'bad_choice'; end if;
  if not p_accept and v_answer = '' then raise exception 'reason_needed'; end if;
  if p_accept and a.kind = 'limit' then   -- only the decision they wrote about, not a newer one
    delete from public.restrictions where profile_id = a.profile_id and created_at = a.decided returning * into r;
    v_lifted := r.profile_id is not null;
    if v_lifted then
      perform public.audit('user.restrict', a.profile_id, jsonb_build_object('messages', false, 'comments', false, 'posts', false, 'days', null, 'reason', 'appeal',
        'before', jsonb_build_object('messages', r.no_messages, 'comments', r.no_comments, 'posts', r.no_posts, 'until', r.until)));
    end if;
  elsif p_accept and exists (select 1 from public.banned_accounts where owner_id = a.owner_id and created_at = a.decided) then
    perform public.unban_profile_owner(a.profile_id);
    v_lifted := true;
  end if;
  update public.appeals set status = case when p_accept then 'accepted' else 'declined' end, answer = v_answer, answered_by = public.me(), answered_at = now() where id = p_id;
  perform public.give_notice(a.profile_id, 'message', 'We looked again',
    case when p_accept then case when v_lifted then 'You were right to ask: the ' || case a.kind when 'limit' then 'limit' else a.kind end || ' is lifted.' else 'You were right to ask. It is already over.' end
         else 'The ' || a.kind || ' stays as it is.' end || case when v_answer = '' then '' else E'\n\n' || v_answer end);
  perform public.audit(case when p_accept then 'appeal.accepted' else 'appeal.declined' end, a.profile_id, jsonb_build_object('appeal_id', p_id, 'kind', a.kind, 'answer', left(v_answer, 300)));
end $$;

revoke all on function public.my_limits(), public.send_appeal(uuid, text), public.staff_appeals(boolean, bigint), public.answer_appeal(bigint, boolean, text) from public, anon;
grant execute on function public.my_limits(), public.send_appeal(uuid, text), public.staff_appeals(boolean, bigint), public.answer_appeal(bigint, boolean, text) to authenticated;

notify pgrst, 'reload schema';
commit;
