begin;
-- Keep the existing signup hook, email signup logic and gender setting intact.
-- Production already skips profile creation for Google. Bring fresh installs up to date.
do $migration$
declare
  d text := pg_get_functiondef('public.handle_new_user()'::regprocedure);
  marker text := '  if v_username = '''' then';
begin
  if position('new.raw_app_meta_data' in d) = 0 then
    if position(marker in d) = 0 then raise exception 'check handle_new_user before upgrading'; end if;
    execute replace(d, marker, $part$  if new.raw_app_meta_data ->> 'provider' = 'google' then
    return new;
  end if;
$part$ || marker);
  end if;
end;
$migration$;

-- Profile-dependent write policies require ownership. Stop an unfinished
-- Google account from obtaining an alternate, bot or page through other RPCs.
create or replace function public.require_google_profile_setup()
returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  if exists (
    select 1 from auth.users u
    where u.id = auth.uid()
      and u.raw_app_meta_data ->> 'provider' = 'google'
      and not (coalesce(u.raw_app_meta_data, '{}'::jsonb) ? 'porch_terms_accepted_at')
  ) and not exists (
    select 1 from public.profile_owners po where po.owner_id = auth.uid() and po.is_main
  ) then
    raise exception 'profile_setup_required';
  end if;
  return new;
end;
$$;
revoke all on function public.require_google_profile_setup() from public, anon, authenticated;
drop trigger if exists require_google_profile_setup on public.profiles;
create trigger require_google_profile_setup before insert on public.profiles
  for each row execute function public.require_google_profile_setup();
create or replace function public.finish_google_signup(
  p_username text, p_display_name text, p_agreed boolean, p_terms_version text
)
returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  v_owner uuid := auth.uid();
  v_user auth.users%rowtype;
  v_profile uuid;
  v_username text := lower(trim(coalesce(p_username, '')));
  v_name text := nullif(left(trim(p_display_name), 40), '');
begin
  -- Serialize retries and concurrent onboarding on multiple devices.
  select * into v_user from auth.users where id = v_owner for update;
  if not found or v_user.raw_app_meta_data ->> 'provider' is distinct from 'google'
      or v_user.email_confirmed_at is null or public.is_banned() then
    raise exception 'not_allowed';
  end if;
  select profile_id into v_profile from public.profile_owners
    where owner_id = v_owner and is_main;
  if found then return v_profile; end if;
  if p_agreed is distinct from true or p_terms_version is distinct from '2026-12-29' then
    raise exception 'terms_required';
  end if;
  if v_name is null then raise exception 'name_required'; end if;
  if not public.valid_username(v_username) or v_username ~ 'bot$' then
    raise exception 'bad_username';
  end if;
  update auth.users
    set raw_app_meta_data = coalesce(raw_app_meta_data, '{}'::jsonb)
      || jsonb_build_object('porch_terms_accepted_at', now(), 'porch_terms_version', p_terms_version)
    where id = v_owner;
  insert into public.profiles (username, display_name)
    values (v_username, v_name)
    on conflict (username) do nothing
    returning id into v_profile;
  if v_profile is null then raise exception 'username_taken'; end if;
  insert into public.profile_owners (profile_id, owner_id, is_main)
    values (v_profile, v_owner, true);
  insert into public.account_settings (owner_id, active_profile)
    values (v_owner, v_profile)
    on conflict (owner_id) do update set active_profile = excluded.active_profile;
  return v_profile;
end;
$$;
revoke all on function public.finish_google_signup(text, text, boolean, text) from public, anon;
grant execute on function public.finish_google_signup(text, text, boolean, text) to authenticated;
commit;
