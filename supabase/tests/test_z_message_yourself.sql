-- 197: a chat with yourself
\set ON_ERROR_STOP on
begin;
select id as u_bob from auth.users where email = 'bob@test' \gset
select id as u_alice from auth.users where email = 'alice@test' \gset
select id as bob from public.profiles where username = 'bob' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.start_direct_chat(public.me()) as c \gset
select test.ok(public.start_direct_chat(public.me()) = :'c', 'the same chat each time');
insert into public.messages (chat_id, sender_id, body) values (:'c', public.me(), 'buy rice');
select test.ok((select other_id = public.me() and last_body = 'buy rice' and unread = 0 and not last_seen and member_count = 1 from public.my_chats() where id = :'c'), 'it stands in the list as you');
select test.ok((select count(*) from public.my_chats() where other_id = public.me()) = 1, 'once, and no other chat shows you');
select test.expect_error(format('select public.start_call(%L)', :'c'), 'call_cant');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.ok(not exists (select 1 from public.chats where id = :'c') and not exists (select 1 from public.messages where chat_id = :'c'), 'nobody else sees it');
reset role;
select test.ok(not exists (select 1 from public.chat_streaks where chat_id = :'c'), 'no streak with yourself');
insert into storage.objects(bucket_id, name) values ('chat-media', :'bob' || '/' || :'c' || '/a.jpg');
set role authenticated;
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.delete_my_account();
reset role;
select test.ok(not exists (select 1 from public.chats where id = :'c'), 'it goes with the account');
select test.ok(exists (select 1 from public.files_to_delete where names @> array['chat-media/' || :'bob' || '/' || :'c' || '/a.jpg']), 'its photos too');
rollback;
