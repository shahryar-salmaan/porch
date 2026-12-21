-- One message can contain up to ten photos. The first stays in image_url for older clients.
begin;

alter table public.messages add column if not exists additional_image_urls text[] not null default '{}';

create or replace function public.photo_gallery_matches(p_first text, p_rest text[], p_pattern text)
returns boolean language sql immutable set search_path = public as $$
  select cardinality(p_rest) = 0 or (
    p_first is not null and array_ndims(p_rest) = 1 and cardinality(p_rest) <= 9
    and not exists (select from unnest(p_rest) as photo(url)
                    where url is null or url = p_first or url !~ p_pattern)
    and cardinality(p_rest) = (select count(distinct url) from unnest(p_rest) as photo(url))
  );
$$;
revoke execute on function public.photo_gallery_matches(text, text[], text) from public, anon;
grant execute on function public.photo_gallery_matches(text, text[], text) to authenticated, service_role;

alter table public.messages drop constraint if exists messages_photo_gallery_check;
alter table public.messages add constraint messages_photo_gallery_check check (
  cardinality(additional_image_urls) = 0 or (
    sender_id is not null and kind = 'text' and audio_url is null and deleted_at is null
    and public.photo_gallery_matches(image_url, additional_image_urls,
      '^chat-media/' || sender_id::text || '/' || chat_id::text || '/[a-zA-Z0-9_-]+[.](jpg|jpeg|png|webp|gif)$')
  )
);

create or replace function public.messages_guard_gallery()
returns trigger language plpgsql set search_path = public as $$
begin
  if new.deleted_at is not null then
    new.additional_image_urls := '{}';
  else
    new.additional_image_urls := old.additional_image_urls;
  end if;
  return new;
end;
$$;
revoke execute on function public.messages_guard_gallery() from public, anon;
grant execute on function public.messages_guard_gallery() to authenticated;
drop trigger if exists messages_guard_gallery on public.messages;
create trigger messages_guard_gallery before update on public.messages
for each row execute function public.messages_guard_gallery();

create index if not exists message_additional_image_refs
on public.messages using gin (additional_image_urls);

-- Use the same chat membership, clear-history and deletion checks for every photo.
drop policy if exists "chat attachment read" on storage.objects;
create policy "chat attachment read" on storage.objects for select to authenticated using (
  bucket_id = 'chat-media' and not public.is_banned() and (
    split_part(name, '/', 1) = public.me()::text or exists (
      select from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id
      where cm.profile_id = public.me() and m.id > coalesce(cm.cleared_id, 0)
        and m.deleted_at is null and m.chat_id::text = split_part(storage.objects.name, '/', 2)
        and (m.image_url = 'chat-media/' || storage.objects.name
          or m.audio_url = 'chat-media/' || storage.objects.name
          or m.additional_image_urls @> array['chat-media/' || storage.objects.name])
    )
  )
);

commit;
