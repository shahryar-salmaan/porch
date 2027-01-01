-- 196: somebody who sent several photos together can delete their account
\set ON_ERROR_STOP on
begin;
select id as u_bob from auth.users where email = 'bob@test' \gset
select id as u_alice from auth.users where email = 'alice@test' \gset
select id as bob from public.profiles where username = 'bob' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.create_group('Goodbye', array[(select id from public.profiles where username = 'alice')]) as room \gset
select public.me()::text || '/' || :'room' || '/' as folder \gset
reset role;
insert into storage.objects(bucket_id, name) values ('chat-media', :'folder' || 'a.jpg'), ('chat-media', :'folder' || 'b.jpg'),
  ('photos', :'bob' || '/one.jpg'), ('photos', :'bob' || '/group.jpg') on conflict do nothing;
update public.chats set avatar_url = 'https://test.supabase.co/storage/v1/object/public/photos/' || :'bob' || '/group.jpg' where id = :'room';
set role authenticated;
insert into public.messages(chat_id, sender_id, body, image_url, additional_image_urls)
values (:'room', public.me(), 'two', 'chat-media/' || :'folder' || 'a.jpg', array['chat-media/' || :'folder' || 'b.jpg']) returning id as m \gset
select public.delete_my_account();
reset role;
select test.ok(not exists (select 1 from public.profiles where id = :'bob') and not exists (select 1 from auth.users where id = :'u_bob'), 'the account is gone');
select test.ok((select sender_id is null and cardinality(additional_image_urls) = 1 from public.messages where id = :m), 'the message stays, without a name');
select test.ok((select count(*) from public.files_to_delete where names @> array[:'bob' || '/one.jpg']) = 1, 'the photo is on the list');
select test.ok(not exists (select 1 from public.files_to_delete where names @> array[:'bob' || '/group.jpg']), 'the picture of a group that lives on stays');
-- a message from nobody still can't be written
set role authenticated;
select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, image_url, additional_image_urls) values (%L, null, 'x', 'chat-media/x', array['chat-media/y'])$$, :'room'), 'row-level security');
reset role;
rollback;
