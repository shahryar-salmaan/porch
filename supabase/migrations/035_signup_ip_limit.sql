begin;

create schema if not exists porch_private;
revoke all on schema porch_private from public, anon, authenticated;

create table if not exists porch_private.signup_network_windows (
  address inet primary key,
  expires_at timestamptz not null
);
alter table porch_private.signup_network_windows enable row level security;
revoke all on table porch_private.signup_network_windows from public, anon, authenticated;
create index if not exists signup_network_windows_expires_idx
  on porch_private.signup_network_windows (expires_at);

-- Supabase Auth supplies the request IP in hook metadata. This hook is already
-- installed under Before User Created, so no dashboard change is required.
create or replace function public.porch_require_google_signup(event jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_address inet;
  v_now timestamptz := clock_timestamp();
begin
  if event #>> '{user,app_metadata,provider}' is distinct from 'google' then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'New Porch accounts must continue with Google.'));
  end if;

  begin
    v_address := nullif(trim(event #>> '{metadata,ip_address}'), '')::inet;
  exception when invalid_text_representation then
    v_address := null;
  end;
  if v_address is null then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'Porch could not verify the signup network. Please try again.'));
  end if;

  -- Compare whole addresses and use one key for IPv4 and its mapped IPv6 form.
  v_address := set_masklen(v_address, case family(v_address) when 4 then 32 else 128 end);
  if v_address <<= inet '::ffff:0.0.0.0/96' then
    v_address := inet '0.0.0.0' + (v_address - inet '::ffff:0.0.0.0');
  end if;

  -- Clear expired rows as signups arrive, without waiting on unrelated IPs.
  delete from porch_private.signup_network_windows
    where address in (
      select address from porch_private.signup_network_windows
      where expires_at <= v_now order by expires_at limit 100 for update skip locked
    );

  -- The unique key makes the decision atomic for simultaneous signups.
  insert into porch_private.signup_network_windows as signup_window (address, expires_at)
    values (v_address, v_now + interval '24 hours')
    on conflict (address) do update set expires_at = excluded.expires_at
      where signup_window.expires_at <= v_now;
  if not found then
    return jsonb_build_object('error', jsonb_build_object(
      'http_code', 429, 'message', 'One new Porch account is allowed per network address every 24 hours.'));
  end if;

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

commit;
