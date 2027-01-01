-- 195: a secret link to a group chat
\set ON_ERROR_STOP on
begin;
select id as u_alice from auth.users where email = 'alice@test' \gset
select id as u_bob from auth.users where email = 'bob@test' \gset
select id as u_carol from auth.users where email = 'carol@test' \gset
select id as bob from public.profiles where username = 'bob' \gset
select id as carol from public.profiles where username = 'carol' \gset
delete from public.blocks;
create function pg_temp.inside(g uuid, p uuid) returns boolean language sql security definer as $$ select exists (select 1 from public.chat_members where chat_id = g and profile_id = p) $$;
create function pg_temp.said(g uuid) returns text language sql security definer as $$ select body from public.messages where chat_id = g order by id desc limit 1 $$;
create function pg_temp.inv(g uuid, p uuid) returns text language sql security definer as $$ select answer from porch_private.group_invites where chat_id = g and profile_id = p $$;
set role authenticated;
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.create_group('Linked', '{}'::uuid[]) as g \gset
select test.ok(public.group_link(:'g') = '', 'no link until somebody makes one');
select public.make_group_link(:'g') as code \gset
select test.ok(length(:'code') = 20 and public.make_group_link(:'g') = :'code' and public.group_link(:'g') = :'code', 'one link');
select test.expect_error('select * from porch_private.group_links', 'permission denied');
-- without an account: name, picture, number
set role anon;
select set_config('request.jwt.claim.sub', '', false);
select test.ok((select array_agg(k order by k) from jsonb_object_keys(public.public_chat_link(:'code')) k) = array['approval', 'avatar_url', 'code', 'members', 'name'], 'little is told');
select test.ok(public.public_chat_link(repeat('a', 20)) is null, 'no such link');
select test.expect_error(format($$select public.join_group_link(%L)$$, :'code'), 'permission denied');
set role authenticated;
-- bob joins
select set_config('request.jwt.claim.sub', :'u_bob', false);
select test.expect_error(format($$select public.group_link(%L)$$, :'g'), 'not_allowed');
select test.expect_error(format($$select public.make_group_link(%L)$$, :'g'), 'not_allowed');
select test.ok(not public.public_chat_link(:'code') ? 'chat', 'not in it: no number');
select test.ok(public.join_group_link(:'code') ->> 'state' = 'in' and pg_temp.inside(:'g', :'bob') and pg_temp.said(:'g') like '% joined with the link', 'straight in');
select test.ok(public.join_group_link(:'code') ->> 'chat' = :'g', 'twice does nothing');
select test.ok(public.public_chat_link(:'code') ->> 'chat' = :'g', 'who is in it is told so (199)');
select test.expect_error(format($$select public.stop_group_link(%L)$$, :'g'), 'not_group_admin');
-- removed: an admin decides next time
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.remove_group_member(:'g', :'bob');
select set_config('request.jwt.claim.sub', :'u_bob', false);
select test.ok(public.join_group_link(:'code') ->> 'state' = 'asked' and not pg_temp.inside(:'g', :'bob'), 'removed: asks');
select test.ok(public.join_group_link(:'code') ->> 'state' = 'asked', 'asking twice is once');
select test.ok(not exists (select 1 from public.my_chats() where id = :'g'), 'asking shows nothing of the chat');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.ok((select asked and by_name = '' from public.group_invited(:'g') where id = :'bob'), 'the admin sees who asked with the link');
select public.answer_group_add(:'g', :'bob', true);
select test.ok(pg_temp.inside(:'g', :'bob') and pg_temp.inv(:'g', :'bob') is null, 'the admin let them in');
-- approval on: everyone asks
select public.set_group_approval(:'g', true);
select set_config('request.jwt.claim.sub', :'u_carol', false);
select test.ok(public.join_group_link(:'code') ->> 'state' = 'asked', 'approval');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.answer_group_add(:'g', :'carol', false);
select test.ok(not pg_temp.inside(:'g', :'carol'), 'an admin says no');
-- stopped
select public.stop_group_link(:'g');
select test.ok(public.group_link(:'g') is null and public.public_chat_link(:'code') is null, 'stopped');
select set_config('request.jwt.claim.sub', :'u_carol', false);
select test.expect_error(format($$select public.join_group_link(%L)$$, :'code'), 'link_stopped');
select set_config('request.jwt.claim.sub', :'u_bob', false);
select test.expect_error(format($$select public.make_group_link(%L)$$, :'g'), 'link_stopped');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.ok(public.make_group_link(:'g') <> :'code', 'a new one is another secret');
reset role;
rollback;
