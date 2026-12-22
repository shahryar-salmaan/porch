-- 070: the same privacy rules, checked once per request, not once per row.
--
-- Before: reading 50 messages asked "is this person in this chat?" 50 times, and each answer
-- itself looked up which profile you use and that you own it. Online status asked "may I see
-- them?" for every row, with four lookups each. On a busy day that was most of the server's work.
-- Now the database works out your chats (or the people whose status you may see) once, then
-- checks each row against that list. Who can see what does not change. Safe to run more than once.

begin;

-- The chats the profile in use is a member of (the same test as in_chat).
create or replace function public.my_chat_ids()
returns setof uuid language sql stable security definer set search_path = public as $$
  select chat_id from public.chat_members where profile_id = public.me();
$$;
revoke execute on function public.my_chat_ids() from public, anon;
grant execute on function public.my_chat_ids() to authenticated;

-- The profiles whose online status you may see (the same test as the old policy:
-- your own profiles, or friends whose setting allows it and with no block either way; never pages).
create or replace function public.status_visible_ids()
returns setof uuid language sql stable security definer set search_path = public as $$
  with v as (select public.me() as me)
  select o.id from public.my_profile_ids() as o(id)
    join public.profiles pr on pr.id = o.id and not coalesce(pr.is_page, false)
  union
  select pr.id
    from v
    join public.friendships f on f.status = 'accepted' and (f.requester = v.me or f.addressee = v.me)
    join public.profiles pr on pr.id = case when f.requester = v.me then f.addressee else f.requester end
   where pr.status_visibility in ('everyone', 'friends')
     and not coalesce(pr.is_page, false)
     and not exists (select 1 from public.blocks b
                      where (b.blocker = v.me and b.blocked = pr.id) or (b.blocker = pr.id and b.blocked = v.me));
$$;
revoke execute on function public.status_visible_ids() from public, anon;
grant execute on function public.status_visible_ids() to authenticated;

drop policy if exists "see messages in your chats" on public.messages;
create policy "see messages in your chats" on public.messages for select to authenticated
  using (chat_id in (select public.my_chat_ids())
         or ((select public.has_perm('reports.view')) and exists (select 1 from public.reports r where r.message_id = messages.id)));

drop policy if exists "see your chats" on public.chats;
create policy "see your chats" on public.chats for select to authenticated
  using (id in (select public.my_chat_ids()));

drop policy if exists "see members of your chats" on public.chat_members;
create policy "see members of your chats" on public.chat_members for select to authenticated
  using (chat_id in (select public.my_chat_ids()));

drop policy if exists "see reactions in your chats" on public.message_reactions;
create policy "see reactions in your chats" on public.message_reactions for select to authenticated
  using (public.message_chat(message_id) in (select public.my_chat_ids()));

drop policy if exists "see allowed status" on public.presence;
create policy "see allowed status" on public.presence for select to authenticated
  using (user_id in (select public.status_visible_ids())
         and (state <> 'invisible' or user_id in (select public.my_profile_ids())));

commit;
