-- 107 (and 128): polls in chats: members vote, others can't, and nobody can fake votes.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
select po.owner_id as carol, p.id as p_carol from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'carol' \gset
insert into public.chats (kind, name) values ('group', 'Poll group') returning id as chat \gset
insert into public.chat_members (chat_id, profile_id, role) values (:'chat', :'p_alice', 'member'), (:'chat', :'p_bob', 'admin');
insert into public.chats (kind, direct_key) values ('direct', 'polltest') returning id as direct \gset
insert into public.chat_members (chat_id, profile_id) values (:'direct', :'p_alice'), (:'direct', :'p_bob');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.messages (chat_id, sender_id, body, poll) values (:'chat', :'p_alice', '📊 Dinner?',
  jsonb_build_object('options', '[" Pizza ", "Biryani", ""]'::jsonb, 'votes', jsonb_build_object(:'p_bob', '[0]'::jsonb), 'ended', true)) returning id as poll \gset
select test.ok((select poll from public.messages where id = :poll) = '{"options": ["Pizza", "Biryani"], "multi": false, "ended": false, "votes": {}}'::jsonb, 'choices are tidied and made-up votes dropped');
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, poll) values (%L, %L, 'x', '{"options": ["One"]}')$$, :'chat', :'p_alice'), 'poll_bad');
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, poll) values (%L, %L, 'x', '{"options": ["One", "one"]}')$$, :'chat', :'p_alice'), 'poll_bad');
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, poll) values (%L, %L, 'x', '[]')$$, :'chat', :'p_alice'), 'poll_bad');
insert into public.messages (chat_id, sender_id, body, poll) values (:'direct', :'p_alice', 'Tea?', '{"options": ["a", "b"]}') returning id as two \gset
select test.ok(public.vote_chat_poll(:two, '{0}')->'votes'->:'p_alice' = '[0]', 'one-to-one chats have polls too (128)');
select test.expect_error(format($$update public.messages set poll = null where id = %s$$, :poll), 'permission denied');
select test.expect_error(format($$update public.messages set body = 'Lunch?' where id = %s$$, :poll), 'poll_no_edit');
select test.ok(public.vote_chat_poll(:poll, '{0}')->'votes'->:'p_alice' = '[0]', 'a vote counts');
select test.ok(public.vote_chat_poll(:poll, '{1}')->'votes'->:'p_alice' = '[1]', 'and can be changed');
select test.expect_error(format($$select public.vote_chat_poll(%s, '{0,1}')$$, :poll), 'poll_bad');
select test.expect_error(format($$select public.vote_chat_poll(%s, '{2}')$$, :poll), 'poll_bad');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.vote_chat_poll(:poll, '{0}')->'votes' = jsonb_build_object(:'p_alice', '[1]'::jsonb, :'p_bob', '[0]'::jsonb), 'others'' votes stay');
select test.ok(not public.vote_chat_poll(:poll, '{}')->'votes' ? :'p_bob', 'a vote can be taken back');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format($$select public.vote_chat_poll(%s, '{0}')$$, :two), 'poll_gone');
select test.expect_error(format($$select public.vote_chat_poll(%s, '{0}')$$, :poll), 'poll_gone');
select test.expect_error(format($$select public.end_chat_poll(%s)$$, :poll), 'not_allowed');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((public.end_chat_poll(:poll)->>'ended')::boolean, 'a group admin can end it');
select test.expect_error(format($$select public.vote_chat_poll(%s, '{0}')$$, :poll), 'poll_ended');
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.messages (chat_id, sender_id, body, poll) values (:'chat', :'p_alice', 'Days?', '{"options": ["Fri", "Sat", "Sun"], "multi": true}') returning id as many \gset
select test.ok(public.vote_chat_poll(:many, '{2,0,2}')->'votes'->:'p_alice' = '[0, 2]', 'several choices when allowed');
update public.messages set deleted_at = now() where id = :many;
select test.ok((select poll is null from public.messages where id = :many), 'a deleted poll keeps no votes');
select test.expect_error(format($$select public.vote_chat_poll(%s, '{0}')$$, :many), 'poll_gone');
reset role;
set role anon;
select test.expect_error(format($$select public.vote_chat_poll(%s, '{0}')$$, :poll), 'permission denied');
reset role;
rollback;
