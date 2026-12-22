-- 068: pinned chats are yours alone, only for chats you're in, at most 5.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') and blocked in (:'p_bob', :'p_alice');
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.start_direct_chat(:'p_alice') as chat \gset
insert into public.pinned_chats (profile_id, chat_id) values (:'p_bob', :'chat');
select test.ok((select count(*) from public.pinned_chats) = 1, 'you can pin a chat you are in');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from public.pinned_chats) = 0, 'nobody else sees your pins');
select test.expect_error(format($$insert into public.pinned_chats (profile_id, chat_id) values (%L, %L)$$, :'p_carol', :'chat'), 'row-level security');
select test.expect_error(format($$insert into public.pinned_chats (profile_id, chat_id) values (%L, %L)$$, :'p_bob', :'chat'), 'row-level security');
reset role;
-- the limit
insert into public.chats (kind, name, created_by) select 'group', 'g' || i, :'p_bob' from generate_series(1, 5) i;
insert into public.chat_members (chat_id, profile_id) select id, :'p_bob' from public.chats where kind = 'group' and name ~ '^g[1-5]$' and created_by = :'p_bob'
  on conflict do nothing;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.pinned_chats (profile_id, chat_id) select :'p_bob', id from public.chats where kind = 'group' and name in ('g1', 'g2', 'g3', 'g4') and created_by = :'p_bob';
select test.expect_error(format($$insert into public.pinned_chats (profile_id, chat_id) select %L, id from public.chats where name = 'g5' and created_by = %L$$, :'p_bob', :'p_bob'), 'too_many_pins');
delete from public.pinned_chats where chat_id = :'chat';
select test.ok((select count(*) from public.pinned_chats) = 4, 'unpin');
reset role;
rollback;
