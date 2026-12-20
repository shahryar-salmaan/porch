-- Permit public bot media only for the bot whose folder is in the object path.
-- Keep the existing public photos URL rule for all profiles.
begin;

alter table public.profiles
  drop constraint if exists profiles_avatar_url_check,
  drop constraint if exists profiles_cover_url_check,
  add constraint profiles_avatar_url_check check (
    avatar_url ~ '^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/photos/'
    or (is_bot is true and avatar_url ~ ('^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/bot-avatars/' || id::text || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]jpg$'))
  ) not valid,
  add constraint profiles_cover_url_check check (
    cover_url ~ '^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/photos/'
    or (is_bot is true and cover_url ~ ('^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/bot-avatars/' || id::text || '/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]jpg$'))
  ) not valid;

create or replace function public.save_bot_profile_media(
  p_bot uuid, p_display_name text, p_bio text, p_avatar_url text, p_cover_url text
)
returns void language plpgsql security definer set search_path = pg_catalog, public as $$
begin
  if auth.uid() is null or public.is_banned() or not public.my_bot(p_bot) then
    raise exception 'not your bot';
  end if;
  update public.profiles
     set display_name = coalesce(nullif(left(trim(p_display_name), 40), ''), display_name),
         bio = left(coalesce(p_bio, ''), 160),
         avatar_url = coalesce(p_avatar_url, avatar_url),
         cover_url = coalesce(p_cover_url, cover_url)
   where id = p_bot and is_bot is true;
end;
$$;
revoke all on function public.save_bot_profile_media(uuid, text, text, text, text) from public, anon;
grant execute on function public.save_bot_profile_media(uuid, text, text, text, text) to authenticated;

commit;
