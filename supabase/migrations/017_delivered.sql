-- ============================================================
-- 017: "Delivered", like Messenger.
-- Each chat member now also remembers the newest message that reached one of their
-- devices (the app or the website loaded it, or a phone got its notification).
-- A message then shows Sending… → Sent → Delivered → Seen.
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- Safe to run more than once.
-- ============================================================

alter table public.chat_members add column if not exists last_delivered_id bigint not null default 0;

-- "Everything in my chats has reached this device": marks the newest message of every
-- chat of every profile (and page) you own. Only ever moves forward. It only changes
-- your own markers, so it needs no input and can't touch anyone else's.
create or replace function public.mark_delivered()
returns void language sql security definer set search_path = public as $$
  update public.chat_members cm
     set last_delivered_id = x.last_id
    from (
      select c.chat_id, c.profile_id, (select max(m.id) from public.messages m where m.chat_id = c.chat_id) as last_id
        from public.chat_members c
       where c.profile_id in (select profile_id from public.profile_owners where owner_id = auth.uid()
                              union select page_id from public.page_admins where owner_id = auth.uid())
    ) x
   where cm.chat_id = x.chat_id and cm.profile_id = x.profile_id
     and x.last_id is not null and cm.last_delivered_id < x.last_id;
$$;
revoke all on function public.mark_delivered() from public, anon;
grant execute on function public.mark_delivered() to authenticated;
