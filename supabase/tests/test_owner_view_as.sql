-- Read-only "See as them": authorization, audit, 20-minute expiry, and no role swap.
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
select test.ok((public.owner_view_as_read(:'view_session'::uuid, 'posts')->>'expired')::boolean = false,
  'owner reads a read-only posts snapshot');
select test.ok((public.owner_view_as_read(:'view_session'::uuid, 'profile')->'profile'->>'username') = 'alice',
  'owner sees target profile without changing identity');
select test.ok((public.owner_view_as_read(:'view_session'::uuid, 'chats')->>'expired')::boolean = false,
  'owner can view chat list');
select test.expect_error(format(
  'select public.owner_view_as_read(%L, %L, %L)', :'view_session', 'messages', gen_random_uuid()
), 'not_allowed');
reset role;
-- a chat of theirs: readable, nothing marked read, and opening it is logged once
insert into public.chats (kind, name) values ('group', 'view-as test') returning id as view_chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'view_chat', :'view_target');
select to_jsonb(m) as view_member from public.chat_members m where chat_id = :'view_chat' and profile_id = :'view_target' \gset
set role authenticated;
select test.ok((public.owner_view_as_read(:'view_session'::uuid, 'messages', :'view_chat')->>'expired')::boolean = false, 'owner can open their chat');
select public.owner_view_as_read(:'view_session'::uuid, 'messages', :'view_chat', 1);
reset role;
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_chat'
  and details->>'chat' = :'view_chat' and details->>'reason' = 'support verification check') = 1, 'opening a chat is logged once, with the reason');
select test.ok((select to_jsonb(m) from public.chat_members m where chat_id = :'view_chat' and profile_id = :'view_target') = :'view_member'::jsonb,
  'their read markers stay as they were');
delete from public.chats where id = :'view_chat';
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_enter'
  and target_profile = :'view_target') >= 1, 'start has audit entry');
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_exit'
  and target_profile = :'view_target') = 0, 'not exited early');

-- Expired read commits the exit audit instead of rolling it back.
update public.owner_view_as_sessions set last_active_at = now() - interval '21 minutes'
  where id = :'view_session';
set role authenticated;
select test.ok((public.owner_view_as_read(:'view_session'::uuid)->>'expired')::boolean,
  'server expires an idle session');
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
select test.ok((public.owner_view_as_read(:'view_session3'::uuid)->>'expired')::boolean, 'ends after two hours');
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
