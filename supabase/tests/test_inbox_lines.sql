-- 118: the chats list says who wrote last (in groups) and knows a sticker from a photo
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select display_name as bob_name from public.profiles where id = :'p_bob' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.create_group('Lines fixture', array[:'p_alice'::uuid]) as room \gset
insert into public.messages(chat_id, sender_id, body) values (:'room', public.me(), 'hello all');
select test.ok((select last_sender_name is null and not last_sticker from public.my_chats() where id = :'room'), 'your own message carries no name');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select last_sender_name = :'bob_name' from public.my_chats() where id = :'room'), 'in a group, the writer''s name shows');
select test.ok(not exists(select from public.my_chats() where kind = 'direct' and last_sender_name is not null), 'one-to-one chats need no name');
select test.ok((select last_sticker from public.my_chats() where id = :'room') is false, 'words are not a sticker');

reset role;
insert into public.messages(chat_id, sender_id, body, image_url)
  values (:'room', :'p_bob', '', 'https://x.supabase.co/storage/v1/object/public/photos/' || :'p_bob' || '/stickers/porch2-cat.webp');
set role authenticated;
select test.ok((select last_sticker and last_has_image from public.my_chats() where id = :'room'), 'a sticker is known as a sticker');
select test.ok((select last_sticker from public.chat_inbox(false) where id = :'room'), 'and in the ignored list''s function too');

set role anon;
select test.expect_error('select * from public.my_chats()', 'permission denied');
rollback;
