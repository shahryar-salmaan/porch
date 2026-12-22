-- 053: A fairer limit on new accounts per network.
--
-- The rule added during the spam attack (one new account per IP address every
-- 24 hours) lived only in the database, not in this repository. It also hurt
-- real people: mobile networks in Bangladesh put thousands of phones behind one
-- shared IP address, so one sign-up blocked everyone else on it for a day. And a
-- spammer on IPv6 could dodge it by changing to the next address.
--
-- New rule, per network:
--   - at most 3 new accounts per hour and 10 per 24 hours;
--   - IPv6 addresses count per /64 block (one home or phone connection), so
--     moving to the next IPv6 address does not get round the limit.
--
-- The function keeps its old name, so Supabase Auth's "Before User Created" hook
-- keeps calling it with no dashboard change. Safe to run more than once.
-- To change the numbers later, edit porch_private.signup_limits (see the end).

begin;

create schema if not exists porch_private;
revoke all on schema porch_private from public, anon, authenticated;

-- One row per new account: which network it came from, and when.
create table if not exists porch_private.signup_attempts (
  id         bigint generated always as identity primary key,
  network    inet not null,
  created_at timestamptz not null default now()
);
alter table porch_private.signup_attempts enable row level security;
revoke all on table porch_private.signup_attempts from public, anon, authenticated;
create index if not exists signup_attempts_network_idx on porch_private.signup_attempts (network, created_at desc);
create index if not exists signup_attempts_created_idx on porch_private.signup_attempts (created_at);

-- The limits, in one place.
create table if not exists porch_private.signup_limits (
  id         boolean primary key default true check (id),
  per_hour   integer not null default 3 check (per_hour > 0),
  per_day    integer not null default 10 check (per_day > 0)
);
alter table porch_private.signup_limits enable row level security;
revoke all on table porch_private.signup_limits from public, anon, authenticated;
insert into porch_private.signup_limits (id) values (true) on conflict (id) do nothing;

-- The network an address belongs to: the whole IPv4 address, or its IPv6 /64.
create or replace function porch_private.signup_network(p_address text)
returns inet language plpgsql immutable set search_path = '' as $$
declare
  v inet;
begin
  begin
    v := nullif(trim(p_address), '')::inet;
  exception when invalid_text_representation then
    return null;
  end;
  if v is null then return null; end if;
  v := set_masklen(v, case family(v) when 4 then 32 else 128 end);
  -- An IPv4 address written in IPv6 form counts as that IPv4 address.
  if v <<= inet '::ffff:0.0.0.0/96' then
    return inet '0.0.0.0' + (v - inet '::ffff:0.0.0.0');
  end if;
  if family(v) = 6 then return network(set_masklen(v, 64)); end if;
  return v;
end;
$$;
revoke all on function porch_private.signup_network(text) from public, anon, authenticated;

create or replace function public.porch_require_google_signup(event jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_network inet;
  v_now timestamptz := clock_timestamp();
  v_limits porch_private.signup_limits;
  v_hour integer;
  v_day integer;
begin
  if coalesce(event #>> '{user,app_metadata,provider}', '') not in ('email', 'google')
      or event #>> '{user,is_anonymous}' = 'true' then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'Use email and password or continue with Google to create a Porch account.'));
  end if;

  v_network := porch_private.signup_network(event #>> '{metadata,ip_address}');
  if v_network is null then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'Porch could not verify the signup network. Please try again.'));
  end if;

  select * into v_limits from porch_private.signup_limits where id;
  -- One sign-up at a time per network, so two at once can't both slip under the limit.
  perform pg_advisory_xact_lock(hashtext('porch-signup:' || v_network::text));

  select count(*) filter (where created_at > v_now - interval '1 hour'), count(*)
    into v_hour, v_day
    from porch_private.signup_attempts
    where network = v_network and created_at > v_now - interval '24 hours';

  if v_hour >= coalesce(v_limits.per_hour, 3) or v_day >= coalesce(v_limits.per_day, 10) then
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

-- The old one-per-day table is no longer used.
drop table if exists porch_private.signup_network_windows;

commit;

-- To change the limits later (example: 5 per hour, 20 per day):
--   update porch_private.signup_limits set per_hour = 5, per_day = 20;
