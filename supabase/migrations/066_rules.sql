-- 066: the app's rules in one place, changed from the Admin panel instead of in SQL.
--
-- Before this, the limits against spam (posts an hour, messages a minute...) were numbers
-- written inside functions, and the sign-up limits were in porch_private.signup_limits.
-- Now each rule has a name, a short explanation, a default, and a safe range. All staff
-- can see them; only the owner can change them, and every change goes in the audit log.
--
-- New rules:
--   - new accounts (the first 24 hours by default) get lower limits, because spam
--     accounts do their damage right after they are made;
--   - a switch to pause all new sign-ups during an attack.
-- Safe to run more than once.

create schema if not exists porch_private;
revoke all on schema porch_private from public, anon, authenticated;

create table if not exists porch_private.rules (
  key        text primary key,
  value      integer not null,
  updated_at timestamptz not null default now(),
  updated_by uuid
);
alter table porch_private.rules enable row level security;
revoke all on table porch_private.rules from public, anon, authenticated;

-- Every rule: its group, name, explanation, default and allowed range.
create or replace function porch_private.rule_catalog()
returns table (key text, grp text, label text, help text, def integer, min_value integer, max_value integer)
language sql immutable set search_path = '' as $$
  values
    ('signup.open',                 'Sign-up',      'New sign-ups open',                 '1 = open, 0 = paused (for example during a spam attack). People who already have an account can still sign in.', 1, 0, 1),
    ('signup.per_hour',             'Sign-up',      'New accounts per network, per hour', 'Many phones in Bangladesh share one network address, so keep this above 1.', 3, 1, 100),
    ('signup.per_day',              'Sign-up',      'New accounts per network, per day',  '', 10, 1, 500),
    ('new.age_hours',               'New accounts', 'An account counts as new for (hours)', 'New accounts get the lower limits below. 0 turns this off.', 24, 0, 720),
    ('new.posts_per_hour',          'New accounts', 'Posts per hour (new accounts)',      '', 5, 1, 500),
    ('new.comments_per_hour',       'New accounts', 'Comments per hour (new accounts)',   '', 30, 1, 2000),
    ('new.friend_requests_per_hour','New accounts', 'Friend requests per hour (new accounts)', 'Spam accounts often send many friend requests first.', 15, 1, 500),
    ('new.messages_per_minute',     'New accounts', 'Messages per minute (new accounts)', '', 15, 1, 500),
    ('posts.per_hour',              'Everyone',     'Posts per hour',                    '', 30, 1, 500),
    ('comments.per_hour',           'Everyone',     'Comments per hour',                 '', 120, 1, 2000),
    ('messages.per_minute',         'Everyone',     'Messages per minute',               '', 40, 1, 500),
    ('friend_requests.per_hour',    'Everyone',     'Friend requests per hour',          '', 50, 1, 500),
    ('follows.per_hour',            'Everyone',     'Follows per hour',                  '', 100, 1, 2000),
    ('reports.per_hour',            'Everyone',     'Reports per hour',                  '', 30, 1, 500)
$$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

-- Bring over sign-up limits changed by hand before (migration 053).
do $$ begin
  if to_regclass('porch_private.signup_limits') is not null then
    insert into porch_private.rules (key, value)
      select 'signup.per_hour', per_hour from porch_private.signup_limits where id
      union all select 'signup.per_day', per_day from porch_private.signup_limits where id
    on conflict (key) do nothing;
  end if;
end $$;

-- A rule's value now (its default if never changed). For the database's own functions only.
create or replace function public.rule(p_key text)
returns integer language sql stable security definer set search_path = '' as $$
  select coalesce((select r.value from porch_private.rules r where r.key = p_key),
                  (select c.def from porch_private.rule_catalog() c where c.key = p_key));
$$;
revoke all on function public.rule(text) from public, anon, authenticated;

-- Admin panel: all rules with their values. Any staff member may look.
create or replace function public.admin_rules()
returns table (key text, grp text, label text, help text, value integer, def integer, min_value integer, max_value integer, updated_at timestamptz)
language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.has_perm('stats.view') then raise exception 'not_allowed'; end if;
  return query
    select c.key, c.grp, c.label, c.help, coalesce(r.value, c.def), c.def, c.min_value, c.max_value, r.updated_at
      from porch_private.rule_catalog() c left join porch_private.rules r on r.key = c.key;
end;
$$;
revoke all on function public.admin_rules() from public, anon;
grant execute on function public.admin_rules() to authenticated;

-- Change a rule: owner only, within its range, written in the audit log.
create or replace function public.admin_set_rule(p_key text, p_value integer)
returns void language plpgsql security definer set search_path = '' as $$
declare c record; v_old integer;
begin
  if not public.has_perm('platform.config') then raise exception 'not_allowed'; end if;
  select * into c from porch_private.rule_catalog() x where x.key = p_key;
  if c.key is null then raise exception 'unknown_rule'; end if;
  if p_value is null or p_value < c.min_value or p_value > c.max_value then
    raise exception 'out_of_range' using hint = format('Between %s and %s.', c.min_value, c.max_value);
  end if;
  v_old := public.rule(p_key);
  insert into porch_private.rules (key, value, updated_at, updated_by) values (p_key, p_value, now(), auth.uid())
  on conflict (key) do update set value = excluded.value, updated_at = now(), updated_by = auth.uid();
  perform public.audit('rule.set', null, jsonb_build_object('rule', p_key, 'from', v_old, 'to', p_value));
end;
$$;
revoke all on function public.admin_set_rule(text, integer) from public, anon;
grant execute on function public.admin_set_rule(text, integer) to authenticated;

-- The spam limits, now from the rules, with lower limits for new accounts.
create or replace function public.enforce_rate_limit()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_n int;
  v_age int := public.rule('new.age_hours');
  v_new boolean := false;
begin
  if auth.uid() is null then return new; end if;
  if v_age > 0 then
    v_new := coalesce((select u.created_at > now() - make_interval(hours => v_age) from auth.users u where u.id = auth.uid()), false);
  end if;
  if tg_table_name = 'posts' then
    select count(*) into v_n from public.posts
     where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids());
    if v_n >= public.rule(case when v_new then 'new.posts_per_hour' else 'posts.per_hour' end) then
      raise exception 'rate_limited' using hint = 'posts'; end if;
  elsif tg_table_name = 'comments' then
    select count(*) into v_n from public.comments
     where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids());
    if v_n >= public.rule(case when v_new then 'new.comments_per_hour' else 'comments.per_hour' end) then
      raise exception 'rate_limited' using hint = 'comments'; end if;
  elsif tg_table_name = 'messages' then
    select count(*) into v_n from public.messages
     where created_at > now() - interval '1 minute' and sender_id in (select public.my_profile_ids());
    if v_n >= public.rule(case when v_new then 'new.messages_per_minute' else 'messages.per_minute' end) then
      raise exception 'rate_limited' using hint = 'messages'; end if;
  elsif tg_table_name = 'friendships' then
    select count(*) into v_n from public.friendships
     where created_at > now() - interval '1 hour' and requester in (select public.my_profile_ids());
    if v_n >= public.rule(case when v_new then 'new.friend_requests_per_hour' else 'friend_requests.per_hour' end) then
      raise exception 'rate_limited' using hint = 'friend requests'; end if;
  elsif tg_table_name = 'follows' then
    select count(*) into v_n from public.follows
     where created_at > now() - interval '1 hour' and follower in (select public.my_profile_ids());
    if v_n >= public.rule('follows.per_hour') then raise exception 'rate_limited' using hint = 'follows'; end if;
  elsif tg_table_name = 'reports' then
    select count(*) into v_n from public.reports
     where created_at > now() - interval '1 hour' and reporter in (select public.my_profile_ids());
    if v_n >= public.rule('reports.per_hour') then raise exception 'rate_limited' using hint = 'reports'; end if;
  end if;
  return new;
end;
$$;
revoke execute on function public.enforce_rate_limit() from public, anon, authenticated;

-- The sign-up check (Supabase Auth's "Before User Created" hook), now from the rules,
-- with the pause switch. Same name, so the dashboard setting stays as it is.
create or replace function public.porch_require_google_signup(event jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_network inet;
  v_now timestamptz := clock_timestamp();
  v_hour integer;
  v_day integer;
begin
  if coalesce(event #>> '{user,app_metadata,provider}', '') not in ('email', 'google')
      or event #>> '{user,is_anonymous}' = 'true' then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'Use email and password or continue with Google to create a Porch account.'));
  end if;

  if public.rule('signup.open') = 0 then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'New sign-ups are paused for a short while. Please try again later.'));
  end if;

  v_network := porch_private.signup_network(event #>> '{metadata,ip_address}');
  if v_network is null then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'Porch could not verify the signup network. Please try again.'));
  end if;

  -- One sign-up at a time per network, so two at once can't both slip under the limit.
  perform pg_advisory_xact_lock(hashtext('porch-signup:' || v_network::text));

  select count(*) filter (where created_at > v_now - interval '1 hour'), count(*)
    into v_hour, v_day
    from porch_private.signup_attempts
    where network = v_network and created_at > v_now - interval '24 hours';

  if v_hour >= public.rule('signup.per_hour') or v_day >= public.rule('signup.per_day') then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 429, 'message', 'Too many new Porch accounts from this network. Please try again later.'));
  end if;

  insert into porch_private.signup_attempts (network, created_at) values (v_network, v_now);
  -- Forget sign-ups older than a day, a few at a time.
  delete from porch_private.signup_attempts
    where id in (select id from porch_private.signup_attempts
                 where created_at < v_now - interval '24 hours' order by created_at limit 100);
  return '{}'::jsonb;
end;
$$;
revoke all on function public.porch_require_google_signup(jsonb) from public, anon, authenticated;
do $$
begin
  if exists (select 1 from pg_roles where rolname = 'supabase_auth_admin') then
    grant execute on function public.porch_require_google_signup(jsonb) to supabase_auth_admin;
  end if;
end;
$$;
