-- 134: photos and voice messages are kept at Cloudflare (cloudflare/photos.js). The database still decides who
-- may add, open and delete each file: the helper asks these functions with the person's own sign-in.
-- The rules are the same as the storage policies (029, 037, 096, 102, 113); change both together.
--  * stored_files: which files there are, whose, and how big, so space and daily use can be limited. Nobody reads it.
--  * ID pictures (verification-ids) are not part of this: they stay where they are, under their own rules.
-- Safe to run again.
begin;
create table if not exists public.stored_files (
  bucket text not null, name text not null, profile_id uuid, bytes bigint not null default 0,
  created_at timestamptz not null default now(), primary key (bucket, name)
);
create index if not exists stored_files_profile on public.stored_files (profile_id, created_at);
alter table public.stored_files enable row level security;
revoke all on public.stored_files from public, anon, authenticated;

-- what is there already
insert into public.stored_files (bucket, name, profile_id, bytes, created_at)
select o.bucket_id, o.name, split_part(o.name, '/', 1)::uuid, coalesce((to_jsonb(o)->'metadata'->>'size')::bigint, 0), coalesce(o.created_at, now())
  from storage.objects o
 where o.bucket_id in ('photos', 'voice', 'chat-media', 'bot-avatars') and split_part(o.name, '/', 1) ~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'
on conflict do nothing;

-- May I put this file here? 'ok', or why not: 'no', 'type', 'big', 'limit' (300 MB a day each), 'full' (9 GB in all).
create or replace function public.file_add(p_bucket text, p_name text, p_bytes bigint, p_type text)
returns text language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare b storage.buckets; v_folder uuid; v_ok boolean;
begin
  if auth.uid() is null or public.is_banned() or p_bytes is null or p_bytes < 1
     or p_name !~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}(/[A-Za-z0-9_-][A-Za-z0-9_.-]{0,119}){1,3}$' then return 'no'; end if;
  v_folder := split_part(p_name, '/', 1)::uuid;
  v_ok := case p_bucket
    when 'photos' then public.owns_folder(p_name)
    when 'bot-avatars' then public.can_manage_bot_avatar(p_name)
    when 'chat-media' then v_folder = public.me() and exists (
      select from public.chat_members cm where cm.profile_id = v_folder and cm.chat_id::text = split_part(p_name, '/', 2))
    else false end;
  if v_ok is not true then return 'no'; end if;
  select * into b from storage.buckets where id = p_bucket;
  if not found or not (coalesce(p_type, '') = any (b.allowed_mime_types)) then return 'type'; end if;
  if p_bytes > b.file_size_limit then return 'big'; end if;
  -- one at a time for each person, so many at once can't slip past the limit
  perform pg_advisory_xact_lock(hashtextextended('file_add:' || v_folder, 0));
  if (select coalesce(sum(f.bytes), 0) + p_bytes from public.stored_files f
       where f.profile_id = v_folder and f.created_at > now() - interval '1 day') > 300 * 1048576::bigint then return 'limit'; end if;
  if (select coalesce(sum(f.bytes), 0) + p_bytes from public.stored_files f) > 9 * 1073741824::bigint then return 'full'; end if;
  insert into public.stored_files (bucket, name, profile_id, bytes) values (p_bucket, p_name, v_folder, p_bytes)
  on conflict (bucket, name) do nothing;
  return 'ok';
end $$;

-- Which of these files from chats may I open? (Yours; a message's you can see; the owner in a logged safety review.)
create or replace function public.file_open(p_names text[])
returns text[] language sql stable security definer set search_path = public, pg_temp as $$
  select coalesce(array_agg(n), '{}') from unnest(p_names[1:50]) n
   where auth.uid() is not null and not public.is_banned()
     and n ~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}/[A-Za-z0-9_.-]{1,120}$'
     and (split_part(n, '/', 1) = public.me()::text
       or exists (select from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id
                   where cm.profile_id = (select public.me()) and m.id > coalesce(cm.cleared_id, 0) and m.deleted_at is null
                     and m.chat_id = split_part(n, '/', 2)::uuid
                     and (m.image_url = 'chat-media/' || n or m.audio_url = 'chat-media/' || n
                       or m.additional_image_urls @> array['chat-media/' || n]))
       or public.owner_viewing_file(n) or public.owner_investigating_file(n))
$$;

-- Deletes files of yours from the list, and says which: the helper then deletes exactly those.
create or replace function public.file_remove(p_bucket text, p_names text[])
returns text[] language sql volatile security definer set search_path = public, pg_temp as $$
  with mine as materialized (
    select n from unnest(p_names[1:1000]) n
     where auth.uid() is not null
       and case p_bucket when 'photos' then public.owns_folder(n) when 'voice' then public.owns_folder(n)
                         when 'bot-avatars' then public.can_manage_bot_avatar(n) else false end
  ), gone as (
    delete from public.stored_files f using mine where f.bucket = p_bucket and f.name = mine.n
  )
  select coalesce(array_agg(n), '{}') from mine
$$;

-- The photos of a profile of yours, for deleting an account (yours, not just a page you help with, as before).
-- Stickers stay: they are in other people's chats.
create or replace function public.my_files(p_profile uuid)
returns setof text language sql stable security definer set search_path = public, pg_temp as $$
  select n from (
    select f.name as n from public.stored_files f where f.bucket = 'photos' and f.profile_id = p_profile
    union
    select o.name from storage.objects o where o.bucket_id = 'photos' and o.name like p_profile::text || '/%'
  ) all_of_them
   where split_part(n, '/', 2) <> 'stickers'
     and exists (select from public.profile_owners where profile_id = p_profile and owner_id = auth.uid())
$$;

revoke all on function public.file_add(text, text, bigint, text), public.file_open(text[]), public.file_remove(text, text[]), public.my_files(uuid) from public, anon;
grant execute on function public.file_add(text, text, bigint, text), public.file_open(text[]), public.file_remove(text, text[]), public.my_files(uuid) to authenticated;
commit;
notify pgrst, 'reload schema';
