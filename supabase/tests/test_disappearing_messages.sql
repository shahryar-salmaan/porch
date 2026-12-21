begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_alice from public.profiles where username = 'alice' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.create_group('Disappearing fixture', array[:'p_alice'::uuid]) as room \gset
insert into public.messages(chat_id, sender_id, body, expires_at)
values (:'room', public.me(), 'Keep this message', now() + interval '2 seconds') returning id as permanent \gset
select test.ok((select expires_at is null from public.messages where id = :permanent), 'client cannot pick a deadline when timer is off');
select public.set_chat_disappearing(:'room', 3600);
select public.set_chat_disappearing(:'room', 3600);
select test.ok((select count(*) from public.messages where chat_id = :'room' and kind = 'system'
  and body like '%set new text messages to disappear%') = 1, 'participants hear about timer changes once');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format('select public.set_chat_disappearing(%L,86400)', :'room'), 'not_group_admin');
select gen_random_uuid() as nonce \gset
insert into public.messages(chat_id, sender_id, body, expires_at, client_id)
values (:'room', public.me(), 'Short-lived text', now() + interval '90 days', :'nonce') returning id as timed \gset
select test.ok((select expires_at - created_at = interval '1 hour' from public.messages where id = :timed),
  'the server stamps the room deadline even for a client-supplied expiry');
select test.ok(exists (select from public.my_chats() where id = :'room' and last_kind = 'temporary' and last_body is null),
  'disappearing contents are excluded from the inbox preview');
select test.expect_error(format(
  'insert into public.messages(chat_id,sender_id,body,image_url) values (%L,public.me(),%L,%L)',
  :'room', 'caption', 'https://test.supabase.co/storage/v1/object/public/photos/a.jpg'), 'disappearing_text_only');
select test.expect_error(format('update public.messages set expires_at = now() where id = %s', :timed), 'permission denied');

select set_config('request.jwt.claim.sub', :'bob', false);
select public.set_chat_disappearing(:'room', 0);
insert into public.messages(chat_id, sender_id, body) values (:'room', public.me(), 'After switching off') returning id as after_off \gset
select test.ok((select expires_at is null from public.messages where id = :after_off)
  and (select expires_at is not null from public.messages where id = :timed), 'switching off applies only to future sends');
insert into public.reports(reporter, message_id, reason) values (public.me(), :timed, 'Expiry test evidence');
reset role;
update public.messages set expires_at = statement_timestamp() - interval '1 second' where id = :timed;

set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists (select from public.messages where id = :timed), 'sender cannot read an expired message');
select test.ok(public.chat_send_expired(:'room', :'nonce'), 'sender can acknowledge an expired outbox retry');
select test.expect_error('select public.expire_chat_messages()', 'permission denied');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not exists (select from public.messages where id = :timed), 'recipient cannot read an expired message');
select test.ok(not public.chat_send_expired(:'room', :'nonce'), 'room membership cannot acknowledge another sender’s nonce');
select test.expect_error(format('insert into public.reports(reporter,message_id,reason) values (public.me(),%s,%L)',
  :timed, 'Too late to report'), 'row-level security');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format('select public.set_chat_disappearing(%L,3600)', :'room'), 'not_allowed');
reset role;

select test.ok(public.expire_chat_messages() = 1, 'cleanup scrubs expired content');
select test.ok(public.expire_chat_messages() = 0, 'cleanup can be run again');
select test.ok((select body = '' and deleted_at is not null from public.messages where id = :timed), 'expired row retains no text');
select test.ok((select body = 'Keep this message' and deleted_at is null from public.messages where id = :permanent),
  'cleanup preserves normal messages');
select test.ok((select reported_body = 'Short-lived text' from public.reports where message_id = :timed),
  'existing safety report retains its evidence');

-- A direct chat must be accepted first. Once open, either participant can set its timer.
insert into auth.users(email, raw_user_meta_data)
values ('timer_sender@test', '{"username":"timersender"}') returning id as timer_sender \gset
insert into auth.users(email, raw_user_meta_data)
values ('timer_recipient@test', '{"username":"timerrecipient"}') returning id as timer_recipient \gset
select id as p_recipient from public.profiles where username = 'timerrecipient' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'timer_sender', false);
select public.start_direct_chat(:'p_recipient') as direct_room \gset
select test.expect_error(format('select public.set_chat_disappearing(%L,86400)', :'direct_room'), 'request_pending');
insert into public.messages(chat_id,sender_id,body) values (:'direct_room',public.me(),'Message request');
select set_config('request.jwt.claim.sub', :'timer_recipient', false);
select public.answer_chat_request(:'direct_room', true);
select public.set_chat_disappearing(:'direct_room', 86400);
select set_config('request.jwt.claim.sub', :'timer_sender', false);
insert into public.messages(chat_id,sender_id,body) values (:'direct_room',public.me(),'Timed direct text') returning id as direct_text \gset
select test.ok((select expires_at - created_at = interval '24 hours' from public.messages where id = :direct_text),
  'accepted direct chats use the shared timer');
rollback;
