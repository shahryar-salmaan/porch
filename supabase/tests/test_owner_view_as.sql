-- Read-only "See as them": authorization, audit, 20-minute expiry, and nothing can be changed.
\set ON_ERROR_STOP 1
\set QUIET 1
\pset tuples_only on
\pset format unaligned
set client_min_messages = warning;

select id as view_owner from auth.users where email = 'owner@test' \gset
select id as view_admin from auth.users where email = 'adam@test' \gset
select id as view_alice from auth.users where email = 'alice@test' \gset
select id as view_target from public.profiles where username = 'alice' \gset
select id as view_self from public.profiles where username = 'shahryar' \gset

\echo 'read-only support view: only owner with recent MFA and a reason'
select set_config('request.jwt.claim.sub', :'view_admin', false);
set role authenticated;
select test.expect_error(format(
  'select public.owner_view_as_start(%L, %L)', :'view_target', 'investigating safety concern'
), 'not_allowed');
reset role;

select set_config('request.jwt.claim.sub', :'view_owner', false);
select set_config('request.jwt.claims', '{}', false);
set role authenticated;
select test.expect_error(format(
  'select public.owner_view_as_start(%L, %L)', :'view_target', 'investigating safety concern'
), 'recent_verification_required');
select set_config('request.jwt.claims',
  jsonb_build_object('aal', 'aal2', 'amr', jsonb_build_array(jsonb_build_object(
    'method', 'totp', 'timestamp', extract(epoch from now())::bigint)))::text, false);
select test.expect_error(format(
  'select public.owner_view_as_start(%L, %L)', :'view_target', 'short'
), 'reason_required');
select test.expect_error(format(
  'select public.owner_view_as_start(%L, %L)', :'view_self', 'support verification check'
), 'not_allowed');
select test.expect_error($$select * from public.owner_view_as_sessions$$, 'permission denied');

select public.owner_view_as_start(:'view_target', 'support verification check')->>'session_id' as view_session \gset
select test.ok(public.owner_view_as_touch(:'view_session'::uuid), 'session is active');
reset role;

\echo 'the view: the app as they see it, and the database refuses every change'
insert into public.chats (kind, name) values ('group', 'view-as test') returning id as view_chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'view_chat', :'view_target');
insert into public.messages (chat_id, sender_id, body, image_url) values (:'view_chat', :'view_target', 'hello', 'chat-media/' || :'view_target' || '/' || :'view_chat' || '/v.jpg');
insert into storage.objects (bucket_id, name) values ('chat-media', :'view_target' || '/' || :'view_chat' || '/v.jpg');
insert into public.mini_notes (id, profile_id, body, created_at) values (gen_random_uuid(), :'view_target', 'older than the rule', now() - interval '1 year');
insert into public.mini_notes (id, profile_id, body) values (gen_random_uuid(), :'view_target', 'newer note');
insert into public.mini_notes (id, profile_id, body, deleted) values (gen_random_uuid(), :'view_target', 'deleted note', true);
insert into public.mini_tasks (id, profile_id, title) values (gen_random_uuid(), :'view_target', 'view task');
insert into public.mini_streaks (id, profile_id, name, started_at) values (gen_random_uuid(), :'view_target', 'view streak', now());
select to_jsonb(m) as view_member from public.chat_members m where chat_id = :'view_chat' and profile_id = :'view_target' \gset
select current_setting('request.jwt.claims') as owner_claims \gset
-- without the header nothing changes
set role authenticated;
begin;
select public.porch_before_request();
select test.ok(auth.uid() = :'view_owner', 'a normal request stays yourself');
select test.ok(current_setting('transaction_read_only') = 'off', 'a normal request can still write');
select test.ok((select count(*) from public.messages where chat_id = :'view_chat') = 0, 'and the owner still can''t read the chat');
select test.ok(not exists (select from storage.objects where name like '%/v.jpg'), 'nor its photo');
commit;
begin; set local role anon; select public.porch_before_request(); commit;
-- with it: their eyes, their chats, no writing
begin;
select set_config('request.headers', json_build_object('x-porch-view', :'view_session')::text, true);
select public.porch_before_request();
select test.ok(auth.uid() = :'view_alice' and public.me() = :'view_target', 'seen as them');
select test.ok(public.staff_role() is null, 'without the owner''s powers');
select test.ok(exists (select from public.chat_members where chat_id = :'view_chat'), 'their chats are listed');
select test.ok((select count(*) from public.messages where chat_id = :'view_chat') = 0, 'messages stay closed until opening the chat is logged');
select test.ok((select count(*) from public.mini_notes) = 0, 'notes stay closed until opening them is logged');
select test.expect_error('insert into public.posts (author_id, body) values (public.me(), ''x'')', 'read-only transaction');
select test.expect_error('update public.chat_members set last_read_id = 999 where profile_id = public.me()', 'read-only transaction');
select test.expect_error('delete from public.posts where author_id = public.me()', 'read-only transaction');
select test.expect_error('select public.mark_delivered()', 'read-only transaction');
select test.expect_error(format('select public.set_active_profile(%L)', :'view_target'), 'read-only transaction');
select test.expect_error('select public.delete_my_account()', 'read-only transaction');
select test.expect_error('set transaction read write', 'read-write mode');
commit;
select test.ok(auth.uid() = :'view_owner' and public.me() <> :'view_target', 'the next request is the owner again');
-- their devices stay private
begin;
select set_config('request.headers', json_build_object('x-porch-view', :'view_session')::text, true), set_config('request.path', '/rpc/my_sessions', true);
select test.expect_error('select public.porch_before_request()', 'view_as_private');
commit;
select set_config('request.path', '', false);
-- opening a chat is logged once, then it can be read
select test.expect_error(format('select public.owner_view_as_open_chat(%L, %L)', :'view_session', gen_random_uuid()), 'not_allowed');
select test.ok(public.owner_view_as_open_chat(:'view_session', :'view_chat'), 'open their chat');
select public.owner_view_as_open_chat(:'view_session', :'view_chat');
select test.ok(exists (select from storage.objects where name like '%/v.jpg'), 'its photo opens');
begin;
select set_config('request.headers', json_build_object('x-porch-view', :'view_session')::text, true);
select public.porch_before_request();
select test.ok((select body from public.messages where chat_id = :'view_chat') = 'hello', 'and its messages');
commit;
select test.ok((select count(*) from public.messages where chat_id = :'view_chat') = 0, 'but not outside the view');
-- their mini apps: nothing before the announced day
reset role;
select test.ok((select starts_at <= now() from porch_private.view_mini_start), 'update 104 starts it at once');
update porch_private.view_mini_start set starts_at = now() + interval '1 day';
set role authenticated;
select test.ok(public.owner_view_as_open_app(:'view_session', 'notes') > now(), 'it starts only on the announced day');
begin;
select set_config('request.headers', json_build_object('x-porch-view', :'view_session')::text, true);
select public.porch_before_request();
select test.ok((select count(*) from public.mini_notes) = 0, 'nothing is shown before that day');
commit;
reset role;
update porch_private.view_mini_start set starts_at = now() - interval '1 hour';
set role authenticated;
-- then: logged first, then only what was added since the rule began; Streaks never
select test.expect_error(format('select public.owner_view_as_open_app(%L, %L)', :'view_session', 'streaks'), 'not_allowed');
select test.ok(public.owner_view_as_open_app(:'view_session', 'notes') <= now(), 'open their notes');
select public.owner_view_as_open_app(:'view_session', 'notes');
begin;
select set_config('request.headers', json_build_object('x-porch-view', :'view_session')::text, true);
select public.porch_before_request();
select test.ok((select string_agg(body, ',') from public.mini_notes) = 'newer note', 'only notes added since, and not deleted ones');
select test.ok((select count(*) from public.mini_tasks) = 0, 'other apps stay closed');
select test.ok((select count(*) from public.mini_streaks) = 0, 'streaks are never shown');
select test.expect_error('update public.mini_notes set body = ''x''', 'read-only transaction');
commit;
select test.ok((select count(*) from public.mini_notes where profile_id = :'view_target') = 0, 'and nothing outside the view');
select test.expect_error('select * from porch_private.view_mini_start', 'permission denied');
select set_config('request.jwt.claim.sub', :'view_admin', false);
select test.ok((select count(*) from public.mini_notes where profile_id = :'view_target') = 0, 'admins can''t read them');
do $$ begin
  if public.owner_view_as_open_app((select gen_random_uuid()), 'notes') is not null then raise exception 'an admin opened an app'; end if;
exception when raise_exception then if sqlerrm = 'an admin opened an app' then raise; end if; end $$;
select set_config('request.jwt.claim.sub', :'view_alice', false);
select test.ok((select count(*) from public.mini_notes where body in ('older than the rule', 'newer note', 'deleted note')) = 3, 'the person still sees all their own');
select set_config('request.jwt.claim.sub', :'view_owner', false);
-- a made-up view, somebody else's, or without two-step sign-in: refused, never run as yourself
select set_config('request.headers', json_build_object('x-porch-view', gen_random_uuid())::text, false);
select test.expect_error('select public.porch_before_request()', 'view_as_ended');
select set_config('request.headers', json_build_object('x-porch-view', :'view_session')::text, false);
select set_config('request.jwt.claims', '{"aal":"aal1"}', false);
select test.expect_error('select public.porch_before_request()', 'view_as_ended');
select set_config('request.jwt.claims', :'owner_claims', false);
select set_config('request.jwt.claim.sub', :'view_alice', false);
select test.expect_error('select public.porch_before_request()', 'view_as_ended');
select set_config('request.jwt.claim.sub', :'view_admin', false);
select test.expect_error('select public.porch_before_request()', 'view_as_ended');
select set_config('request.jwt.claim.sub', :'view_owner', false);
reset role;
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_chat'
  and details->>'chat' = :'view_chat' and details->>'reason' = 'support verification check') = 1, 'opening a chat is logged once, with the reason');
select test.ok((select to_jsonb(m) from public.chat_members m where chat_id = :'view_chat' and profile_id = :'view_target') = :'view_member'::jsonb,
  'their read markers stay as they were');
delete from storage.objects where name like '%/v.jpg';
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_app' and details->>'app' = 'notes'
  and details->>'session' = :'view_session' and details->>'reason' = 'support verification check') = 1, 'opening an app is logged once, with the reason');
delete from public.mini_notes where profile_id = :'view_target' and body in ('older than the rule', 'newer note', 'deleted note');
delete from public.mini_tasks where title = 'view task';
delete from public.mini_streaks where name = 'view streak';
delete from public.chats where id = :'view_chat';
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_enter'
  and target_profile = :'view_target') >= 1, 'start has audit entry');
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_exit'
  and target_profile = :'view_target') = 0, 'not exited early');

-- Expiry commits the exit audit instead of rolling it back.
update public.owner_view_as_sessions set last_active_at = now() - interval '21 minutes'
  where id = :'view_session';
set role authenticated;
select test.expect_error('select public.porch_before_request()', 'view_as_ended');
select test.ok(not public.owner_view_as_touch(:'view_session'::uuid),
  'expired session cannot be reopened');
select public.owner_view_as_end(:'view_session'::uuid, 'manual');
reset role;
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_exit'
  and details->>'session' = :'view_session') = 1, 'expiry logged exactly once');

-- However busy, a session ends after two hours.
set role authenticated;
select public.owner_view_as_start(:'view_target', 'a long support session')->>'session_id' as view_session3 \gset
reset role;
update public.owner_view_as_sessions set started_at = now() - interval '2 hours 1 minute' where id = :'view_session3';
set role authenticated;
select test.ok(not public.owner_view_as_touch(:'view_session3'::uuid), 'ends after two hours');
reset role;

-- Explicit exit is audited too.
set role authenticated;
select public.owner_view_as_start(:'view_target', 'investigating user support issue')->>'session_id' as view_session2 \gset
select public.owner_view_as_end(:'view_session2'::uuid, 'manual');
select test.ok(not public.owner_view_as_touch(:'view_session2'::uuid), 'exit blocks further reading');
reset role;
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_exit'
  and details->>'session' = :'view_session2') = 1, 'manual exit logged once');
select set_config('request.jwt.claims', '{}', false);
select set_config('request.headers', '', false);
