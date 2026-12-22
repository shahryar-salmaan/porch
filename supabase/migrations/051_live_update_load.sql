-- 051: Cut the server load from live updates.
--
-- Before this, every open app was told about every change to posts, likes,
-- comments, profiles, presence and more, and Supabase had to run the privacy
-- rules once per open app for each change. With many people online this grew
-- as (people online) x (activity) and could take the database down.
--
-- The apps now listen only to their own notifications, friendships and chats,
-- and check for new posts with one small request a minute. This migration:
--   - records each message reaction's chat, so apps can listen to the
--     reactions of their own chats only;
--   - adds indexes the privacy rules and "who is online" list need.
-- Migration 052 later stops live updates for the busy public tables.
--
-- Safe to run more than once. Run it in the Supabase SQL editor BEFORE the new
-- website goes live (the website asks for the new reaction column).

begin;

-- 1. Each message reaction remembers its chat ----------------------------------
alter table public.message_reactions add column if not exists chat_id uuid;

-- The database fills it in; whatever an app sends is ignored.
create or replace function public.message_reaction_chat()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  new.chat_id := (select m.chat_id from public.messages m where m.id = new.message_id);
  return new;
end;
$$;
revoke all on function public.message_reaction_chat() from public, anon, authenticated;

drop trigger if exists message_reaction_chat on public.message_reactions;
create trigger message_reaction_chat before insert on public.message_reactions
  for each row execute function public.message_reaction_chat();

update public.message_reactions r set chat_id = m.chat_id
  from public.messages m
  where m.id = r.message_id and r.chat_id is distinct from m.chat_id;

create index if not exists message_reactions_chat_idx on public.message_reactions (chat_id);

-- 2. Indexes -------------------------------------------------------------------
-- "Who is online": apps read only the people seen in the last few minutes.
create index if not exists presence_updated_idx on public.presence (updated_at desc);

-- Lookups the privacy rules, profile pages and account deletion do by person.
create index if not exists likes_user_idx on public.likes (user_id);
create index if not exists comments_author_idx on public.comments (author_id);
create index if not exists blocks_blocked_idx on public.blocks (blocked);
create index if not exists friendships_addressee_idx on public.friendships (addressee);
create index if not exists message_reactions_profile_idx on public.message_reactions (profile_id);
create index if not exists messages_reply_to_idx on public.messages (reply_to) where reply_to is not null;
create index if not exists notifications_actor_idx on public.notifications (actor_id);
create index if not exists notifications_post_idx on public.notifications (post_id) where post_id is not null;
create index if not exists posts_quote_of_idx on public.posts (quote_of) where quote_of is not null;
create index if not exists mentions_author_idx on public.mentions (author);
create index if not exists post_audience_profile_idx on public.post_audience (profile_id);
create index if not exists story_views_viewer_idx on public.story_views (viewer);
create index if not exists relationship_requests_to_idx on public.relationship_requests (to_profile);

commit;
