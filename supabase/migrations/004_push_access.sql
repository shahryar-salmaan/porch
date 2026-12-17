-- ============================================================
-- Porch 004: let the push-notification function read what it needs.
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- Safe to run more than once. Changes no data.
--
-- Newer Supabase projects don't give the server key (service_role) access to
-- tables automatically. The "push" Edge Function uses that key on the server
-- only (it never reaches the app), so it gets just these tables, read-only,
-- plus removing phone addresses that Firebase says are no longer valid.
-- ============================================================

grant usage on schema public to service_role;

grant select on
  public.chats,
  public.chat_members,
  public.profiles,
  public.posts,
  public.blocks,
  public.profile_owners,
  public.banned_accounts,
  public.notification_prefs,
  public.push_devices
to service_role;

grant delete on public.push_devices to service_role;
