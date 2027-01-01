-- 188: a deleted profile's name goes from its messages, and its polls don't stop the deletion. Accounts from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.create_group('Tea', array[:'p_alice']::uuid[]) as room \gset
reset role;
insert into public.messages (chat_id, sender_id, body) values (:'room', :'p_alice', 'plain') returning id as plain \gset
insert into public.messages (chat_id, sender_id, body) values (:'room', :'p_alice', 'taken back') returning id as gone \gset
insert into public.messages (chat_id, sender_id, body, poll) values (:'room', :'p_alice', 'Hers', '{"options":["A","B"]}') returning id as poll \gset
insert into public.messages (chat_id, sender_id, body, reply_to) values (:'room', :'p_bob', 'an answer', :plain) returning id as answer \gset
insert into public.messages (chat_id, sender_id, body, reply_to) values (:'room', :'p_bob', 'another', :poll) returning id as answer2 \gset
update public.messages set deleted_at = now() where id = :gone;
update public.messages set poll = jsonb_set(poll, array['votes', :'p_alice'], '[0]') where id = :poll;
update public.messages set sender_id = null, reply_to = null where id in (:plain, :answer);
select test.ok((select sender_id = :'p_alice' from public.messages where id = :plain) and (select reply_to = :plain from public.messages where id = :answer), 'nobody can take a name or a quote off a message');
update public.messages set sender_id = :'p_bob' where id = :plain;
select test.ok((select sender_id = :'p_alice' from public.messages where id = :plain), 'nor put another name on it');
delete from public.profiles where id = :'p_alice';
select test.ok((select bool_and(sender_id is null) from public.messages where id in (:plain, :gone, :poll)), 'the name goes with the profile');
select test.ok(not exists (select 1 from public.messages m where sender_id is not null and not exists (select 1 from public.profiles p where p.id = m.sender_id)), 'also from lines about the group');
select test.ok((select body = 'plain' from public.messages where id = :plain) and (select body = '' and deleted_at is not null from public.messages where id = :gone)
  and (select poll->'votes' = '{}' from public.messages where id = :poll), 'the rest stays as it was');
delete from public.messages where id = :plain;
select test.ok((select reply_to is null and body = 'an answer' from public.messages where id = :answer) and (select reply_to = :poll from public.messages where id = :answer2), 'a quote goes with its message only');
rollback;
