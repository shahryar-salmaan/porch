-- Apply after 033. Owning several profiles does not combine their inboxes.
-- Keep existing permissive ownership policies and narrow them for client requests.
begin;
drop policy if exists "active profile notifications" on public.notifications;
create policy "active profile notifications" on public.notifications
  as restrictive for all to authenticated
  using (user_id = (select public.me()))
  with check (user_id = (select public.me()));

drop policy if exists "active profile notification settings" on public.notification_prefs;
create policy "active profile notification settings" on public.notification_prefs
  as restrictive for all to authenticated
  using (profile_id = (select public.me()))
  with check (profile_id = (select public.me()));

drop policy if exists "active profile notices" on public.notices;
create policy "active profile notices" on public.notices
  as restrictive for select to authenticated
  using (profile_id = (select public.me()));

drop policy if exists "active profile mentions" on public.mentions;
create policy "active profile mentions" on public.mentions
  as restrictive for select to authenticated
  using ((select public.me()) in (mentioned, author));

-- These helpers are also callable directly as RPCs. Do not expose a private
-- chat identifier or membership when its tables are invisible to the caller.
-- The existing bot send RPC runs as its definer after validating the bot key.
alter function public.message_chat(bigint) security invoker;
alter function public.can_send(uuid, uuid) security invoker;
commit;
