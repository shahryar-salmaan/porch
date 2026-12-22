-- 051: message reactions carry their chat. 052: live updates only for chats,
-- notifications and friendships.
begin;
select test.ok(not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime'
  and tablename in ('posts', 'likes', 'comments', 'profiles', 'presence', 'follows', 'stories')),
  'busy public tables no longer send live updates');
select test.ok((select count(*) from pg_publication_tables where pubname = 'supabase_realtime'
  and tablename in ('messages', 'chats', 'chat_members', 'message_reactions', 'notifications', 'friendships')) = 6,
  'chats, notifications and friendships still send live updates');
select test.ok(not exists (select 1 from public.message_reactions r join public.messages m on m.id = r.message_id
  where r.chat_id is distinct from m.chat_id), 'existing reactions know their chat');

select id as bob from auth.users where email = 'bob@test' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.create_group('Live fixture', array[:'p_alice'::uuid]) as room \gset
select public.create_group('Other fixture', array[:'p_alice'::uuid]) as other \gset
insert into public.messages (chat_id, sender_id, body) values (:'room', public.me(), 'React to me') returning id as msg \gset
-- An app trying to file the reaction under another chat is ignored.
insert into public.message_reactions (message_id, profile_id, emoji, chat_id) values (:msg, public.me(), 'love', :'other');
select test.ok((select chat_id from public.message_reactions where message_id = :msg) = :'room'::uuid,
  'a new reaction records the chat of its message');
select test.ok(not has_function_privilege('authenticated', 'public.message_reaction_chat()', 'execute'),
  'the reaction trigger cannot be called directly');
reset role;
rollback;
