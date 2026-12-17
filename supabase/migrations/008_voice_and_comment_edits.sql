-- 008: voice messages work, and comments can be edited.
--  * Voice: uploading a voice clip was refused. Storage reads a file back right
--    after saving it, and the "voice" bucket (update 005) had no rule letting you
--    see your own files, unlike "photos". This adds the same rule photos have.
--  * Comments: their author can fix the text. An "edited" time is kept, and only
--    the text can change (not the post, the author or the time).
-- Safe to run more than once.

-- ------------------------------------------------------------ voice clips

drop policy if exists "list own voice" on storage.objects;
create policy "list own voice" on storage.objects for select to authenticated
  using (bucket_id = 'voice' and exists (
    select 1 from public.profile_owners
     where profile_id::text = (storage.foldername(name))[1] and owner_id = auth.uid()));

-- ------------------------------------------------------------ comment edits

alter table public.comments add column if not exists edited_at timestamptz;

-- Only the text can be changed, and only by the person who wrote it.
revoke update on public.comments from anon, authenticated;
grant update (body) on public.comments to authenticated;

drop policy if exists "edit own comments" on public.comments;
create policy "edit own comments" on public.comments for update to authenticated
  using (public.owns(author_id))
  with check (public.owns(author_id) and not public.is_banned() and not public.owner_banned(author_id));

-- Keeps everything but the text as it was, and notes when it was edited.
create or replace function public.comments_edit_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  new.post_id := old.post_id;
  new.author_id := old.author_id;
  new.created_at := old.created_at;
  if new.body is distinct from old.body then new.edited_at := now(); else new.edited_at := old.edited_at; end if;
  return new;
end;
$$;
revoke execute on function public.comments_edit_guard() from public, anon, authenticated;
drop trigger if exists comments_edit_guard on public.comments;
create trigger comments_edit_guard before update on public.comments
  for each row execute function public.comments_edit_guard();
