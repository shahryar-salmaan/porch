begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_alice from public.profiles where username = 'alice' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.create_group('Ignore fixture', array[:'p_alice'::uuid]) as room \gset
insert into public.messages(chat_id, sender_id, body) values (:'room', public.me(), 'before ignoring');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_chat_ignored(:'room', true);
select public.set_chat_ignored(:'room', true);
select test.ok(exists(select from public.chat_inbox(true) where id = :'room')
  and not exists(select from public.my_chats() where id = :'room'), 'ignored chat moves out of normal inbox');
insert into public.messages(chat_id, sender_id, body) values (:'room', public.me(), 'from Alice') returning id as alice_message \gset

select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not exists(select from public.ignored_chats where chat_id = :'room')
  and exists(select from public.my_chats() where id = :'room'), 'other people cannot see your ignore status');
insert into public.messages(chat_id, sender_id, body) values (:'room', public.me(), 'new message @alice');
insert into public.message_reactions(message_id, profile_id, emoji) values (:alice_message, public.me(), '❤️');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(exists(select from public.messages where chat_id = :'room' and body = 'new message @alice')
  and not exists(select from public.my_chats() where id = :'room'), 'new messages stay in the ignored chat');
select test.ok(not exists(select from public.notifications where chat_id = :'room'
  and kind in ('mention', 'message_reaction')), 'ignore silences mentions and reactions');

select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format('select public.set_chat_ignored(%L,true)', :'room'), 'not_allowed');
select test.ok(not exists(select from public.chat_inbox(true) where id = :'room'), 'nonmembers cannot list the chat');

select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_chat_ignored(:'room', false);
select test.ok(exists(select from public.my_chats() where id = :'room'), 'restoring a chat brings back the same thread');
rollback;
