-- 143: your recent calls are yours alone; the owner's list has numbers only, with whom is in an investigation.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
select po.owner_id as dave, p.id as p_dave from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username not in ('alice', 'bob') and not p.is_bot and po.owner_id not in (:'alice', :'bob')
   and not exists (select from public.account_settings s where s.owner_id = po.owner_id and s.active_profile <> p.id) limit 1 \gset
delete from public.blocks where blocker in (:'p_alice', :'p_bob') and blocked in (:'p_alice', :'p_bob');
delete from public.restrictions where profile_id in (:'p_alice', :'p_bob');
update public.account_settings set active_profile = null where owner_id in (:'alice', :'bob');
delete from public.chats where direct_key = least(:'p_alice', :'p_bob') || ':' || greatest(:'p_alice', :'p_bob');
insert into public.chats (kind, direct_key, created_by) values ('direct', least(:'p_alice', :'p_bob') || ':' || greatest(:'p_alice', :'p_bob'), :'p_alice') returning id as chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'chat', :'p_alice'), (:'chat', :'p_bob');
alter table public.messages disable trigger messages_call_guard;
insert into public.messages (chat_id, sender_id, body, call) values (:'chat', :'p_alice', 'x', '{"result":"answered","seconds":192}'),
  (:'chat', :'p_bob', 'x', '{"result":"missed"}'), (:'chat', :'p_bob', 'only words', null);
alter table public.messages enable trigger messages_call_guard;
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select count(*) = 2 and bool_and(person_id = :'p_bob') from public.recent_calls()), 'two calls, both with the other person');
select test.ok((select mine and answered and seconds = 192 from public.recent_calls() order by id limit 1), 'my call, answered');
select test.ok((select not mine and not answered and seconds is null from public.recent_calls() order by id desc limit 1), 'a missed one from them');
select test.ok((select count(*) = 1 from public.recent_calls((select max(id) from public.recent_calls()))), 'the next page');
select test.expect_error('select * from public.owner_top_callers(7)', 'not_allowed');
select set_config('request.jwt.claim.sub', :'dave', false);
select test.ok((select count(*) = 0 from public.recent_calls() where chat_id = :'chat'), 'a stranger sees none of it');
reset role;
update public.chat_members set cleared_id = (select max(id) from public.messages) where chat_id = :'chat' and profile_id = :'p_alice';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select count(*) = 0 from public.recent_calls()), 'a cleared chat takes its calls along');
reset role;
delete from public.staff_roles where owner_id = :'dave' or role = 'owner';
insert into public.staff_roles (owner_id, role) values (:'dave', 'owner');
set role authenticated;
select set_config('request.jwt.claim.sub', :'dave', false);
select test.ok((select seconds >= 192 and calls >= 1 and started >= 1 from public.owner_top_callers(7) where id = :'p_alice'), 'the caller counts');
select test.ok((select seconds >= 192 and started >= 1 from public.owner_top_callers(7) where id = :'p_bob'), 'the other one talked as long');
reset role;
update public.staff_roles set role = 'admin' where owner_id = :'dave';
set role authenticated;
select test.expect_error('select * from public.owner_top_callers(7)', 'not_allowed');
reset role;
rollback;
