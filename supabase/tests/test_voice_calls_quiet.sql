-- 175: "Do not disturb" sends nothing to the phone and rings nowhere; it ends by itself; only friends learn why.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
delete from public.blocks where blocker in (:'p_alice', :'p_bob') and blocked in (:'p_alice', :'p_bob');
delete from public.restrictions where profile_id in (:'p_alice', :'p_bob');
update public.account_settings set active_profile = null where owner_id in (:'alice', :'bob');
delete from public.chats where direct_key = least(:'p_alice', :'p_bob') || ':' || greatest(:'p_alice', :'p_bob');
insert into public.chats (kind, direct_key, created_by) values ('direct', least(:'p_alice', :'p_bob') || ':' || greatest(:'p_alice', :'p_bob'), :'p_alice') returning id as chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'chat', :'p_alice'), (:'chat', :'p_bob');
insert into public.push_devices (owner_id, token) values (:'bob', 'bob-phone-0123456789012345678901234567890') on conflict do nothing;
update public.profiles set status_visibility = 'friends' where id = :'p_bob';
delete from public.friendships where :'p_alice' in (requester, addressee) and :'p_bob' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_alice', :'p_bob', 'accepted');
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_alice', 'hello') returning id as msg \gset
select test.ok(jsonb_array_length(public.push_message_facts(:msg)->'people') = 1 and public.push_person_facts(:'p_bob') is not null, 'normally it reaches the phone');

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.set_status('dnd', now() + interval '1 hour');
select test.ok((select status = 'dnd' from public.profiles where id = :'p_bob') and (select quiet_until > now() from public.notification_prefs where profile_id = :'p_bob'), 'on, for an hour');
select test.expect_error($$select public.set_status('asleep')$$, 'bad_status');
select test.expect_error(format($$select porch_private.quiet(%L)$$, :'p_bob'), 'permission denied');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select count(*) = 0 from public.notification_prefs where profile_id = :'p_bob'), 'nobody else sees when it ends');
select test.expect_error(format($$select public.start_call(%L)$$, :'chat'), 'call_off');
reset role;
select test.ok(public.push_message_facts(:msg)->'people' = '[]'::jsonb and public.push_person_facts(:'p_bob') is null, 'nothing goes to the phone');

-- someone who may not see the status hears it ring; nothing rings at the other side
update public.profiles set status_visibility = 'nobody' where id = :'p_bob';
set role authenticated;
select public.start_call(:'chat') as call \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.my_ringing_call() is null, 'an open Porch stays quiet too');
reset role;
select test.ok(public.push_call_facts(:'call') is null, 'and the phone');

update public.notification_prefs set quiet_until = now() - interval '1 second' where profile_id = :'p_bob';
select test.ok(public.push_person_facts(:'p_bob') is not null and public.push_call_facts(:'call') is not null, 'it ends by itself, also while Porch is closed');
set role authenticated;
select public.set_status('dnd');
select test.ok((select quiet_until is null from public.notification_prefs where profile_id = :'p_bob'), 'without an end');
reset role;
select test.ok(public.push_person_facts(:'p_bob') is null, 'quiet until turned off');
set role authenticated;
select public.set_status('auto', now() + interval '1 hour');
reset role;
select test.ok(public.push_person_facts(:'p_bob') is not null and (select quiet_until is null from public.notification_prefs where profile_id = :'p_bob'), 'and back');
select test.ok(not has_function_privilege('anon', 'public.set_status(text, timestamptz)', 'execute') and not has_function_privilege('authenticated', 'public.push_phones(uuid)', 'execute') and not has_function_privilege('authenticated', 'public.call_rings(uuid, uuid)', 'execute'), 'grants');
rollback;
