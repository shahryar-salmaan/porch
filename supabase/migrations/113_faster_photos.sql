-- 113: two requests that made the small server work much too hard (it froze for five minutes on 23 Dec 2026).
-- What people may see doesn't change. Safe to run more than once.
--
--   1. Opening a photo or voice message in a chat: the rule looked through every message of all your chats for it.
--      The file's name says which chat it belongs to, so now only that chat is searched, newest first.
--   2. "Is there a newer post?", asked every minute by every open app: it checked who may see each post there is,
--      then took the newest. With this index it starts at the newest and stops there.

create index if not exists posts_newest_idx on public.posts (id desc nulls last);

drop policy if exists "chat attachment read" on storage.objects;
create policy "chat attachment read" on storage.objects for select to authenticated using (
  bucket_id = 'chat-media' and not public.is_banned() and (
    split_part(name, '/', 1) = public.me()::text or exists (
      select from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id
      where cm.profile_id = (select public.me()) and m.id > coalesce(cm.cleared_id, 0)
        and m.deleted_at is null
        -- the chat's id is the second part of the name (person/chat/file); worked out once,
        -- as an id, so the index finds that chat and no other is read
        and m.chat_id = (select case when split_part(storage.objects.name, '/', 2) ~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'
                              then split_part(storage.objects.name, '/', 2)::uuid end)
        and (m.image_url = 'chat-media/' || storage.objects.name
          or m.audio_url = 'chat-media/' || storage.objects.name
          or m.additional_image_urls @> array['chat-media/' || storage.objects.name])
    )
  )
);
