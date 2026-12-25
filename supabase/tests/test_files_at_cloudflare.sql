-- Update 134: the database decides who may add, open and delete a file kept at Cloudflare.
\set ON_ERROR_STOP on
begin;
reset role;
insert into auth.users (id, email, raw_user_meta_data) values
 ('f1340000-0000-0000-0000-000000000001', 'f1@example.com', '{"username":"file_ann","display_name":"Ann","birth_date":"1999-01-01"}'),
 ('f1340000-0000-0000-0000-000000000002', 'f2@example.com', '{"username":"file_ben","display_name":"Ben","birth_date":"1999-01-01"}'),
 ('f1340000-0000-0000-0000-000000000003', 'f3@example.com', '{"username":"file_cat","display_name":"Cat","birth_date":"1999-01-01"}');
select id as ann from public.profiles where username = 'file_ann' \gset
select id as ben from public.profiles where username = 'file_ben' \gset
insert into public.chats (id, kind) values ('f1340000-0000-4000-8000-0000000000aa', 'direct');
insert into public.chat_members (chat_id, profile_id) values ('f1340000-0000-4000-8000-0000000000aa', :'ann'), ('f1340000-0000-4000-8000-0000000000aa', :'ben') on conflict do nothing;
\set chat f1340000-0000-4000-8000-0000000000aa
select :'ann' || '/' || :'chat' || '/1-a.jpg' as pic, :'ann' || '/1-a.jpg' as photo \gset

select set_config('request.jwt.claim.sub', 'f1340000-0000-0000-0000-000000000001', true);
set local role authenticated;
select test.ok(public.file_add('photos', :'photo', 1000, 'image/jpeg') = 'ok', 'own photo');
select test.ok(public.file_add('photos', :'ann' || '/stickers/a-b.webp', 1000, 'image/webp') = 'ok', 'own sticker');
select test.ok(public.file_add('chat-media', :'pic', 1000, 'image/jpeg') = 'ok', 'own chat photo');
select test.ok(public.file_add('photos', :'ben' || '/1-a.jpg', 1000, 'image/jpeg') = 'no', 'not in another folder');
select test.ok(public.file_add('chat-media', :'ann' || '/f1340000-0000-4000-8000-0000000000bb/1.jpg', 1000, 'image/jpeg') = 'no', 'not in a chat you are not in');
select test.ok(public.file_add('verification-ids', :'photo', 1000, 'image/jpeg') = 'no', 'ID pictures never');
select test.ok(public.file_add('photos', :'ann' || '/../x.jpg', 1000, 'image/jpeg') = 'no', 'odd names never');
select test.ok(public.file_add('photos', :'ann' || '/x.html', 1000, 'text/html') = 'type', 'only pictures');
select test.ok(public.file_add('photos', :'ann' || '/big.jpg', 6000000, 'image/jpeg') = 'big', 'size limit');
insert into public.messages (chat_id, sender_id, body, image_url) values (:'chat', :'ann', '', 'chat-media/' || :'pic');
select test.expect_error('select * from public.stored_files', 'permission denied');

select set_config('request.jwt.claim.sub', 'f1340000-0000-0000-0000-000000000002', true);
select test.ok(public.file_open(array[:'pic', :'ann' || '/' || :'chat' || '/other.jpg', 'x', null]) = array[:'pic'], 'someone in the chat opens what was sent, nothing else');
select test.ok(public.file_remove('photos', array[:'photo']) = '{}' and public.file_remove('chat-media', array[:'pic']) = '{}', 'cannot delete others');
select test.ok((select count(*) from public.my_files(:'ann')) = 0, 'cannot list others');
select set_config('request.jwt.claim.sub', 'f1340000-0000-0000-0000-000000000003', true);
select test.ok(public.file_open(array[:'pic']) = '{}', 'a stranger opens nothing');
reset role;
update public.messages set deleted_at = now() where image_url = 'chat-media/' || :'pic';
select set_config('request.jwt.claim.sub', 'f1340000-0000-0000-0000-000000000002', true);
set local role authenticated;
select test.ok(public.file_open(array[:'pic']) = '{}', 'a deleted message opens nothing');

reset role;
insert into public.stored_files (bucket, name, profile_id, bytes) values ('photos', :'ann' || '/much.jpg', :'ann', 314000000);
select set_config('request.jwt.claim.sub', 'f1340000-0000-0000-0000-000000000001', true);
set local role authenticated;
select test.ok(public.file_add('photos', :'ann' || '/2.jpg', 2000000, 'image/jpeg') = 'limit', 'a day has a limit');
select test.ok((select array_agg(f order by f) from public.my_files(:'ann') f) = array[:'photo', :'ann' || '/much.jpg'], 'own photos, stickers stay');
select test.ok(public.file_remove('photos', array[:'photo', :'ben' || '/1.jpg']) = array[:'photo'], 'own photo deleted');
select test.ok((select count(*) from public.my_files(:'ann')) = 1, 'and off the list');
reset role;
insert into public.stored_files (bucket, name, profile_id, bytes, created_at) values ('photos', :'ben' || '/huge.jpg', :'ben', 9663676416, now() - interval '9 days');
select set_config('request.jwt.claim.sub', 'f1340000-0000-0000-0000-000000000002', true);
set local role authenticated;
select test.ok(public.file_add('photos', :'ben' || '/3.jpg', 1000, 'image/jpeg') = 'full', 'stops before Cloudflare charges');
reset role;
insert into public.banned_accounts (owner_id, reason) values ('f1340000-0000-0000-0000-000000000002', 'x');
set local role authenticated;
select test.ok(public.file_add('chat-media', :'ben' || '/' || :'chat' || '/1.jpg', 10, 'image/jpeg') = 'no', 'banned: nothing');
reset role;
select test.ok(not has_function_privilege('anon', 'public.file_open(text[])', 'execute') and not has_function_privilege('anon', 'public.file_add(text,text,bigint,text)', 'execute'), 'not without a sign-in');
rollback;
