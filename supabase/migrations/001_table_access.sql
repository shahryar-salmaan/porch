-- ============================================================
-- Fix: "stuck on Loading" after signing in.
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- Safe to run more than once.
-- ============================================================

-- Table access for signed-in people.
-- Newer Supabase projects no longer give the app access to new tables
-- automatically, so Porch grants it here. Row level security still decides
-- which rows each person can see or change, and the lines after the first
-- three take back the changes people must only make through functions.
grant usage on schema public to anon, authenticated;
grant select, insert, update, delete on all tables in schema public to authenticated;
grant usage, select on all sequences in schema public to authenticated;
revoke all on public.profile_badges from anon;
grant select on public.profile_badges to authenticated;
revoke insert, update, delete on public.profile_owners, public.account_settings from anon, authenticated;
revoke update on public.profiles from anon, authenticated;
grant update (username, display_name, bio, avatar_url, status, activity,
              status_visibility, share_app_activity, share_web_activity, message_privacy,
              cover_url, follow_privacy)
  on public.profiles to authenticated;
revoke update on public.friendships from anon, authenticated;
grant update (status) on public.friendships to authenticated;
revoke insert, update on public.notifications from anon, authenticated;
grant update (read) on public.notifications to authenticated;
revoke insert, update on public.profile_details from anon, authenticated;
grant insert (profile_id, visibility, current_city, hometown, places, work, education, hobbies, website,
              birthday, relationship_status) on public.profile_details to authenticated;
grant update (visibility, current_city, hometown, places, work, education, hobbies, website,
              birthday, relationship_status) on public.profile_details to authenticated;
revoke update on public.relationship_requests from anon, authenticated;
revoke update on public.follows from anon, authenticated;
revoke update on public.stories from anon, authenticated;
revoke update, delete on public.story_views from anon, authenticated;
revoke insert, update, delete on public.chats, public.chat_members from anon, authenticated;
grant update (last_read_id) on public.chat_members to authenticated;
revoke update, delete on public.messages from anon, authenticated;
grant update (body, deleted_at) on public.messages to authenticated;
revoke update, delete on public.verification_requests from anon, authenticated;
revoke insert, update, delete on public.banned_accounts from anon, authenticated;
revoke insert, update, delete on public.bots from anon, authenticated;
revoke select on public.bots from anon, authenticated;
grant select (profile_id, owner_id, can_post, can_read, request_note, created_at) on public.bots to authenticated;
revoke insert, update, delete on public.page_admins from anon, authenticated;
revoke insert, update, delete on public.communities from anon, authenticated;
revoke insert, update, delete on public.community_members from anon, authenticated;
