-- Update 133: the chats list sends only what changed, and only yours.
\set ON_ERROR_STOP on
\echo 'Only what changed (133)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('wa@test', '{"username":"whatann","display_name":"Ann"}'), ('wb@test', '{"username":"whatbob","display_name":"Bob"}'), ('wc@test', '{"username":"whatcat","display_name":"Cat"}');
select id as a from public.profiles where username='whatann' \gset
select id as b from public.profiles where username='whatbob' \gset
select id as c from public.profiles where username='whatcat' \gset
select id as au from auth.users where email='wa@test' \gset
select id as cu from auth.users where email='wc@test' \gset
insert into public.chats(kind) values ('direct') returning id as one \gset
insert into public.chats(kind) values ('direct') returning id as two \gset
insert into public.chat_members(chat_id,profile_id) values (:'one',:'a'),(:'one',:'b'),(:'two',:'a'),(:'two',:'c');
insert into public.messages(chat_id,sender_id,body) values (:'one',:'b','hello'),(:'two',:'c','hi');
insert into public.friendships(requester,addressee,status) values (:'b',:'a','pending'),(:'a',:'c','pending');
set local role authenticated;
set local request.jwt.claim.sub = :'au';
select public.my_chats_since() as first \gset
select test.ok(jsonb_array_length(:'first'::jsonb->'rows') = 2 and :'first'::jsonb->'gone' = '[]', 'the first time: every chat');
select test.ok((select jsonb_agg(to_jsonb(m) order by m.id) from public.my_chats() m) = (select jsonb_agg(r order by (r->>'id')::uuid) from jsonb_array_elements(:'first'::jsonb->'rows') r), 'the same rows as before');
select :'first'::jsonb->'marks' as marks \gset
select test.ok(public.my_chats_since(:'marks') = '{"rows":[],"marks":{},"gone":[]}', 'nothing changed: nothing sent');
reset role;
insert into public.messages(chat_id,sender_id,body) values (:'one',:'b','again');
set local role authenticated;
select public.my_chats_since(:'marks') as next \gset
select test.ok(jsonb_array_length(:'next'::jsonb->'rows') = 1 and :'next'::jsonb->'rows'->0->>'last_body' = 'again' and :'next'::jsonb->'marks' ? :'one', 'a new message: only that chat');
select test.ok(public.my_chats_since(:'marks'::jsonb || (:'next'::jsonb->'marks')) = '{"rows":[],"marks":{},"gone":[]}', 'and then nothing again');
reset role;
delete from public.chat_members where chat_id = :'two' and profile_id = :'a';
set local role authenticated;
select test.ok(public.my_chats_since(:'marks')->'gone' = jsonb_build_array(:'two'), 'a chat you left is named');
select test.ok(jsonb_array_length(public.my_chats_since('[1]')->'rows') = 1 and jsonb_array_length(public.my_chats_since(null)->'rows') = 1, 'nonsense counts as having nothing');
select test.ok(public.incoming_requests() = 1, 'one request waits (the one you sent is not counted)');
set local request.jwt.claim.sub = :'cu';
select test.ok(jsonb_array_length(public.my_chats_since(:'marks')->'rows') <= 1 and not public.my_chats_since()::text like '%again%', 'someone else gets only their own');
select test.ok(not has_function_privilege('anon','public.my_chats_since(jsonb)','execute') and not has_function_privilege('anon','public.incoming_requests()','execute'), 'signed in only');
rollback;
