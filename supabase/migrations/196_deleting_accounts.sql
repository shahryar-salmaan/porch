begin;
-- 196: Deleting an account failed for everybody who had once sent several photos together in a chat: when somebody goes, their
-- name is taken off their messages, and the rule for several photos demanded that a sender is there. The apps delete the
-- pictures first, so the account stayed behind with empty places where its photos were (1 Jan 2027).
--  1. The rule is now about messages that have a sender. New ones still can't be written without one (the policies decide that).
--  2. The database itself puts the photos on the list of files to delete (144), in the same step as the account: either
--     everything goes or nothing does. Also for deleting one of your other profiles, whose photos stayed behind until now.
-- Safe to run again.
set local lock_timeout = '3s';
alter table public.messages drop constraint if exists messages_photo_gallery_check;
alter table public.messages add constraint messages_photo_gallery_check check (
  cardinality(additional_image_urls) = 0 or (
    kind = 'text' and audio_url is null and deleted_at is null
    and (sender_id is null or public.photo_gallery_matches(image_url, additional_image_urls,
      '^chat-media/' || sender_id::text || '/' || chat_id::text || '/[a-zA-Z0-9_-]+[.](jpg|jpeg|png|webp|gif)$'))
  )
);

/** The profile's photos go on the list of files to delete, except a picture a group still shows. */
create or replace function porch_private.photos_go(p_profile uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_names text[];
begin
  select array_agg(n) into v_names from (
    select f.name n from public.stored_files f where f.bucket = 'photos' and f.profile_id = p_profile
    union
    select o.name from storage.objects o where o.bucket_id = 'photos' and o.name like p_profile::text || '/%'
  ) x where split_part(n, '/', 1) = p_profile::text and split_part(n, '/', 2) <> 'stickers'
    and not exists (select 1 from public.chats c where c.avatar_url like '%/' || n || '%')
    and not exists (select 1 from public.communities c where c.cover_url like '%/' || n || '%');
  if v_names is null then return; end if;
  delete from public.stored_files where bucket = 'photos' and name = any(v_names);
  insert into public.files_to_delete (names)
  select array_agg(n) from unnest(v_names) with ordinality u(n, i) group by (i - 1) / 100;
end $$;
revoke all on function porch_private.photos_go(uuid) from public, anon, authenticated;

create or replace function public.delete_my_account()
returns void language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'not signed in'; end if;
  perform porch_private.photos_go(profile_id) from public.profile_owners where owner_id = auth.uid();
  delete from public.profiles
   where id in (select profile_id from public.profile_owners where owner_id = auth.uid());
  delete from public.profiles
   where id in (select profile_id from public.bots where owner_id = auth.uid());
  delete from public.profiles
   where id in (select page_id from public.page_admins where owner_id = auth.uid() and role = 'owner');
  delete from auth.users where id = auth.uid();
end;
$$;

create or replace function public.delete_profile(p uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.profile_owners
                 where profile_id = p and owner_id = auth.uid() and not is_main) then
    raise exception 'not an alternative profile of yours';
  end if;
  perform porch_private.photos_go(p);
  delete from public.profiles where id = p;
end;
$$;
revoke all on function public.delete_my_account(), public.delete_profile(uuid) from public, anon;
grant execute on function public.delete_my_account(), public.delete_profile(uuid) to authenticated;
commit;
