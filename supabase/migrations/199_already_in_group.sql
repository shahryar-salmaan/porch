-- 199: who follows a group chat's link and is already in it is told so, instead of "Join the group". Only then the link
-- also gives the chat's own number, so the button can open it. Everybody else sees what they saw before. Safe to re-run.
begin;
create or replace function public.public_chat_link(p_code text)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('code', l.code, 'name', c.name, 'avatar_url', c.avatar_url, 'approval', c.add_approval,
    'members', (select count(*) from public.chat_members m where m.chat_id = c.id))
    || case when exists (select 1 from public.chat_members m where m.chat_id = c.id and m.profile_id = public.me())
         then jsonb_build_object('chat', c.id) else '{}'::jsonb end
  from porch_private.group_links l join public.chats c on c.id = l.chat_id
  where l.code = lower(p_code) and public.rule('web.pages') <> 0;
$$;
revoke all on function public.public_chat_link(text) from public;
grant execute on function public.public_chat_link(text) to anon, authenticated;
notify pgrst, 'reload schema';
commit;
