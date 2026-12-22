-- 052: Stop live updates for the busy public tables.
--
-- New apps (website, and Android from the version that ships with 051) no
-- longer listen to posts, likes, comments, profiles, presence and the like.
-- Older Android versions still do, and keep costing the server for every
-- change. This stops Supabase sending those changes at all.
--
-- WHEN TO RUN: after most people have the new Android version. An older
-- Android version asks for these tables when it connects; Supabase can then
-- refuse its whole live connection, so its chats stop updating live until the
-- person updates the app (messages still arrive as phone notifications).
-- In an emergency (server going down), it is fine to run it straight away.
--
-- Safe to run more than once. Undo: add the tables back with
--   alter publication supabase_realtime add table public.posts;  (and so on)

begin;

do $$
declare t text;
begin
  if not exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    return;
  end if;
  foreach t in array array[
    'posts', 'likes', 'comments', 'reposts', 'profiles', 'presence', 'notes',
    'follows', 'stories', 'post_tags', 'shared_activity', 'comment_reactions',
    'community_members'
  ] loop
    if exists (select 1 from pg_publication_tables
               where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t) then
      execute format('alter publication supabase_realtime drop table public.%I', t);
    end if;
  end loop;
  -- The tables the apps still listen to (filtered to the person's own rows).
  foreach t in array array[
    'messages', 'chats', 'chat_members', 'message_reactions', 'notifications',
    'friendships', 'site_announcement'
  ] loop
    if to_regclass('public.' || t) is not null
       and not exists (select 1 from pg_publication_tables
                       where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t) then
      execute format('alter publication supabase_realtime add table public.%I', t);
    end if;
  end loop;
end $$;

commit;
