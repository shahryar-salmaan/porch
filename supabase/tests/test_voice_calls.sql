-- 140: calls between two people: who may call, one device answers, one line stays in the chat, nobody can fake it.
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
insert into public.push_devices (owner_id, token) values (:'bob', 'bob-phone-0123456789012345678901234567890') on conflict do nothing;
set role authenticated;

select set_config('request.jwt.claim.sub', :'alice', false);
select public.start_call(:'chat') as call \gset
select test.ok(public.call_open(:'call'), 'the caller may talk');
select test.ok((select state = 'ringing' and callee = :'p_bob' from public.calls where id = :'call'), 'it rings at the other');
select test.ok(not public.answer_call(:'call', 'x'), 'you cannot answer your own call');
select test.expect_error(format($$update public.calls set state = 'active' where id = %L$$, :'call'), 'permission denied');
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, call) values (%L, %L, 'x', '{"result":"answered"}')$$, :'chat', :'p_alice'), 'not_allowed');
select test.expect_error(format($$select public.push_call_facts(%L)$$, :'call'), 'permission denied');

select set_config('request.jwt.claim.sub', :'dave', false);
select test.ok((select count(*) = 0 from public.calls where id = :'call') and not public.call_open(:'call') and not public.answer_call(:'call', 'd'), 'nobody else sees or answers it');
select public.end_call(:'call');
select test.expect_error(format($$select public.start_call(%L)$$, :'chat'), 'call_cant');

select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.my_ringing_call()->>'id' = :'call', 'the other finds the ringing call (and a stranger could not end it)');
select test.ok(public.start_call(:'chat') = :'call', 'calling back while it rings takes the same call');
select test.ok(public.answer_call(:'call', 'phone'), 'answered on the phone');
select test.ok(not public.answer_call(:'call', 'tablet'), 'the tablet is too late');
select test.ok(public.answer_call(:'call', 'phone'), 'asking twice is fine');
reset role;
update public.calls set answered_at = now() - interval '192 seconds' where id = :'call';
set role authenticated;
select public.end_call(:'call'); select public.end_call(:'call');
select test.ok((select count(*) = 1 and bool_and(body = '📞 Voice call · 3:12' and sender_id = :'p_alice' and (call->>'seconds')::int = 192) from public.messages where chat_id = :'chat'), 'one line, from the caller, with the time');
select test.ok((select last_read_id = (select max(id) from public.messages where chat_id = :'chat') from public.chat_members where chat_id = :'chat' and profile_id = :'p_bob'), 'it is not unread');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$update public.messages set body = 'x' where chat_id = %L$$, :'chat'), 'not_allowed');

select public.start_call(:'chat') as call \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select public.end_call(:'call', 'declined');
select test.ok((select body = '📞 Missed voice call' and not (call ? 'seconds') from public.messages where chat_id = :'chat' order by id desc limit 1), 'declined reads as missed');
select test.ok(not public.answer_call(:'call', 'phone') and public.my_ringing_call() is null, 'over is over');

-- muted: no ringing; "Let people call me" off: no calls
update public.chat_members set muted_until = now() + interval '1 day' where chat_id = :'chat' and profile_id = :'p_bob';
select set_config('request.jwt.claim.sub', :'alice', false);
select public.start_call(:'chat') as call \gset
reset role;
select test.ok(public.push_call_facts(:'call') is null, 'a muted chat does not ring');
update public.chat_members set muted_until = null where chat_id = :'chat';
select test.ok(public.push_call_facts(:'call')->'caller'->>'id' = :'p_alice' and public.push_call_facts(:'call')->'phones' ? 'bob-phone-0123456789012345678901234567890', 'who rings, and where');
insert into public.notification_prefs (profile_id, calls) values (:'p_bob', false) on conflict (profile_id) do update set calls = false;
set role authenticated;
select test.expect_error(format($$select public.start_call(%L)$$, :'chat'), 'call_off');
reset role;
update public.notification_prefs set calls = true where profile_id = :'p_bob';
insert into public.blocks (blocker, blocked) values (:'p_bob', :'p_alice');
set role authenticated;
select test.expect_error(format($$select public.start_call(%L)$$, :'chat'), 'call_cant');
reset role;
delete from public.blocks where blocker = :'p_bob' and blocked = :'p_alice';
-- the hourly tidying
update public.calls set created_at = now() - interval '10 minutes' where id = :'call';
select public.tidy_calls();
select test.ok((select state = 'ended' and result = 'missed' from public.calls where id = :'call'), 'a forgotten call ends');
update public.calls set created_at = now() - interval '2 days'; select public.tidy_calls();
select test.ok((select count(*) = 0 from public.calls), 'old rows go');
rollback;
