-- 132: a forwarded message says so, and that can't be changed; its photos live in the new chat's own folder.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
insert into public.chats (kind, name, created_by) values ('group', 'One', :'p_alice') returning id as one \gset
insert into public.chats (kind, name, created_by) values ('group', 'Two', :'p_alice') returning id as two \gset
insert into public.chat_members (chat_id, profile_id) values (:'one', :'p_alice'), (:'two', :'p_alice');
select 'chat-media/' || :'p_alice' || '/' || :'one' || '/1-a.jpg' as here, 'chat-media/' || :'p_alice' || '/' || :'two' || '/1-a.jpg' as there,
       'chat-media/' || :'p_alice' || '/' || :'two' || '/1-b.jpg' as there2 \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.messages (chat_id, sender_id, body) values (:'one', :'p_alice', 'plain') returning id as plain \gset
insert into public.messages (chat_id, sender_id, body, image_url, additional_image_urls, forwarded) values (:'two', :'p_alice', '', :'there', array[:'there2'], true) returning id as msg \gset
select test.ok((select not forwarded from public.messages where id = :plain), 'an ordinary message is not marked');
select test.ok((select forwarded from public.messages where id = :msg), 'a forwarded one is');
select test.expect_error(format($$update public.messages set forwarded = false where id = %s$$, :msg), 'permission denied');
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, image_url, forwarded) values (%L, %L, '', %L, true)$$, :'two', :'p_alice', :'here'), 'messages_image_url_check');
reset role;
rollback;
