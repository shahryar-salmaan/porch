-- No real users or messages. This fixture is discarded at the end.
\set ON_ERROR_STOP on
begin;
insert into auth.users(email,raw_user_meta_data) values
 ('delivery168a@test','{"username":"receipt168a","display_name":"Viewer"}'),
 ('delivery168b@test','{"username":"receipt168b","display_name":"Sender"}');
select id as uid from auth.users where email='delivery168a@test' \gset
select id as viewer from public.profiles where username='receipt168a' \gset
select id as sender from public.profiles where username='receipt168b' \gset
insert into public.chats(kind) values ('direct') returning id as opened \gset
insert into public.chats(kind) values ('direct') returning id as pending \gset
insert into public.chats(kind) values ('direct') returning id as declined \gset
insert into public.chats(kind) values ('direct') returning id as empty_chat \gset
insert into public.chat_members(chat_id,profile_id,request_state) values
 (:'opened',:'viewer','open'),(:'opened',:'sender','open'),
 (:'pending', :'viewer','open'),(:'pending',:'sender','open'),
 (:'declined',:'viewer','open'),(:'declined',:'sender','open'),
 (:'empty_chat',:'viewer','open');
insert into public.messages(chat_id,sender_id,body) values
 (:'opened',:'sender','first'),(:'pending',:'sender','request'),(:'declined',:'sender','declined');
insert into public.messages(chat_id,sender_id,body) values (:'opened',:'sender','second') returning id as latest \gset
-- Messages arrive before a request is declined.
update public.chat_members set request_state='pending' where chat_id=:'pending' and profile_id=:'viewer';
update public.chat_members set request_state='declined' where chat_id=:'declined' and profile_id=:'viewer';
-- Isolate delivery from side effects of creating a chat or inserting a message.
update public.chat_members set last_delivered_id=0 where profile_id in (:'viewer',:'sender');
set local role authenticated;
set local request.jwt.claim.sub = :'uid';
select public.mark_delivered();
reset role;
select test.ok((select last_delivered_id=:latest and last_read_id=0 from public.chat_members
 where profile_id=:'viewer' and chat_id=:'opened'), 'delivery advances to newest without marking read');
select test.ok((select bool_and(last_delivered_id=0) from public.chat_members
 where profile_id=:'sender' or (profile_id=:'viewer' and chat_id<>:'opened')),
 'pending, declined, empty and other member receipts stay untouched');
select ctid::text as prior_tid from public.chat_members where chat_id=:'opened' and profile_id=:'viewer' \gset
set local role authenticated;
select public.mark_delivered();
reset role;
select test.ok((select ctid::text=:'prior_tid' from public.chat_members
 where profile_id=:'viewer' and chat_id=:'opened'), 'no write when already delivered');
select test.ok(not has_function_privilege('anon','public.mark_delivered()','execute'),'delivery requires sign-in');
rollback;
