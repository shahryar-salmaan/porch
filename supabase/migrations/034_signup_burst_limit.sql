-- Install in the Supabase SQL Editor, then select this function under
-- Authentication > Hooks > Before User Created (Postgres).
begin;

create or replace function public.porch_before_user_created(event jsonb)
returns jsonb
language plpgsql
set search_path = ''
as $$
begin
  -- Serialise signup checks until the Auth transaction commits. Parallel
  -- signups retry instead of consuming the hook's short timeout waiting.
  if not pg_catalog.pg_try_advisory_xact_lock(194301, 34) then
    return pg_catalog.jsonb_build_object('error', pg_catalog.jsonb_build_object(
      'http_code', 429, 'message', 'Porch is busy with new accounts. Please try again shortly.'));
  end if;

  -- A project-wide ceiling also applies when signups come from different IPs.
  if exists (
    select 1
    from auth.users
    where created_at > pg_catalog.clock_timestamp() - interval '10 minutes'
    offset 7 limit 1
  ) then
    return pg_catalog.jsonb_build_object('error', pg_catalog.jsonb_build_object(
      'http_code', 429, 'message', 'Porch has reached its signup limit. Please try again in 10 minutes.'));
  end if;

  return '{}'::jsonb;
end;
$$;

revoke all on function public.porch_before_user_created(jsonb) from public, anon, authenticated;
-- Production supplies this role. The local SQL test harness has no Auth service.
do $$
begin
  if exists (select 1 from pg_catalog.pg_roles where rolname = 'supabase_auth_admin') then
    grant usage on schema public to supabase_auth_admin;
    grant execute on function public.porch_before_user_created(jsonb) to supabase_auth_admin;
  end if;
end;
$$;

commit;
