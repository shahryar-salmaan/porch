begin;

-- Enable this function as the Supabase Before User Created hook before
-- allowing new users to sign up. Existing sign-ins do not call this hook.
create or replace function public.porch_require_google_signup(event jsonb)
returns jsonb
language sql
set search_path = ''
as $$
  select case when event #>> '{user,app_metadata,provider}' = 'google' then '{}'::jsonb
    else jsonb_build_object('error', jsonb_build_object(
      'http_code', 403, 'message', 'New Porch accounts must continue with Google.'))
  end;
$$;

revoke all on function public.porch_require_google_signup(jsonb) from public, anon, authenticated;
do $$
begin
  if exists (select 1 from pg_roles where rolname = 'supabase_auth_admin') then
    grant usage on schema public to supabase_auth_admin;
    grant execute on function public.porch_require_google_signup(jsonb) to supabase_auth_admin;
  end if;
end;
$$;

create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(coalesce(new.raw_user_meta_data ->> 'username', '')));
  v_name     text := nullif(left(trim(coalesce(new.raw_user_meta_data ->> 'display_name', '')), 40), '');
  v_base     text;
  v_profile  uuid;
  i          int := 0;
begin
  -- Google accounts choose their Porch identity and accept terms after authentication.
  if new.raw_app_meta_data ->> 'provider' = 'google' then
    return new;
  end if;

  if v_username = '' then
    -- No username given (should not happen from the apps): make one from the email.
    v_base := left(regexp_replace(lower(split_part(coalesce(new.email, ''), '@', 1)), '[^a-z0-9]', '', 'g'), 12);
    if char_length(v_base) < 3 then v_base := 'user'; end if;
    loop
      v_username := v_base || floor(random() * 90000 + 10000)::int::text;
      exit when public.valid_username(v_username) and v_username !~ 'bot$'
            and not exists (select 1 from public.profiles where username = v_username);
      i := i + 1;
      if i > 20 then raise exception 'username_taken'; end if;
    end loop;
  elsif not public.valid_username(v_username) or v_username ~ 'bot$' then
    raise exception 'bad_username';
  elsif exists (select 1 from public.profiles where username = v_username) then
    raise exception 'username_taken';
  end if;

  insert into public.profiles (username, display_name)
  values (v_username, coalesce(v_name, v_username))
  returning id into v_profile;
  insert into public.profile_owners (profile_id, owner_id, is_main) values (v_profile, new.id, true);
  insert into public.account_settings (owner_id, active_profile) values (new.id, v_profile)
  on conflict (owner_id) do update set active_profile = excluded.active_profile;
  return new;
end;
$$;
revoke execute on function public.handle_new_user() from public, anon, authenticated;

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

  if p_agreed is distinct from true or p_terms_version is distinct from '2026-12-20' then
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
