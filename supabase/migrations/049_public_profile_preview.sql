-- Existing profiles are never made public by this migration.
begin;
alter table public.profiles add column if not exists public_preview_enabled boolean not null default false;

create or replace function public.clear_private_profile_preview()
returns trigger language plpgsql set search_path = '' as $$
begin
  if new.is_private or new.is_page or new.is_bot then
    new.public_preview_enabled := false;
  end if;
  return new;
end;
$$;
revoke all on function public.clear_private_profile_preview() from public, anon, authenticated, service_role;
drop trigger if exists clear_private_profile_preview on public.profiles;
create trigger clear_private_profile_preview before update of is_private, is_page, is_bot, public_preview_enabled
on public.profiles for each row execute function public.clear_private_profile_preview();

create or replace function public.set_public_profile_preview(p_profile uuid, p_enabled boolean)
returns boolean language plpgsql security definer set search_path = '' as $$
declare changed boolean;
begin
  update public.profiles p set public_preview_enabled = p_enabled
   where p.id = p_profile and p.id = public.me() and public.owns(p.id) and not public.is_banned()
     and not p.is_bot and not p.is_page and (not p_enabled or not p.is_private)
   returning p.public_preview_enabled into changed;
  if not found then raise exception 'public_preview_unavailable' using errcode = '42501'; end if;
  return changed;
end;
$$;
revoke all on function public.set_public_profile_preview(uuid, boolean) from public, anon, authenticated, service_role;
grant execute on function public.set_public_profile_preview(uuid, boolean) to authenticated;

-- Only the Edge Function can call this lookup. It can neither list profiles
-- nor fetch the underlying profile row, posts, or About details through it.
create or replace function public.get_public_profile_preview(p_username text)
returns table (username text, display_name text, avatar_url text, bio text)
language sql stable security definer set search_path = '' as $$
  select p.username, p.display_name, p.avatar_url, p.bio
    from public.profiles p
   where p.username = p_username and p.public_preview_enabled
     and not p.is_private and not p.is_page and not p.is_bot
     and not public.owner_banned(p.id);
$$;
revoke all on function public.get_public_profile_preview(text) from public, anon, authenticated, service_role;
grant execute on function public.get_public_profile_preview(text) to service_role;
notify pgrst, 'reload schema';
commit;
