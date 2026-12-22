-- 059: close friends for stories.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
-- bob is friends with alice and carol; nobody blocks anybody
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') and blocked in (:'p_bob', :'p_alice', :'p_carol');
delete from public.friendships where :'p_bob' in (requester, addressee) and (:'p_alice' in (requester, addressee) or :'p_carol' in (requester, addressee));
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted'), (:'p_bob', :'p_carol', 'accepted');
update public.profiles set is_private = false where id = :'p_bob';

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.close_friends (owner_id, friend_id) values (public.me(), :'p_alice');
insert into public.stories (profile_id, text_body, audience) values (public.me(), 'Only for close friends', 'close_friends')
  returning id as story \gset
select test.expect_error(format('insert into public.close_friends (owner_id, friend_id) values (%L, %L)', :'p_alice', :'p_bob'), 'row-level security');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(exists (select 1 from public.stories where id = :story), 'someone on the list sees the story');
select test.ok(not exists (select 1 from public.close_friends where owner_id = :'p_bob'), 'the list itself stays private');

select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists (select 1 from public.stories where id = :story), 'a friend not on the list does not');
select test.ok(not public.is_close_friend(:'p_bob', :'p_alice'), 'nobody can probe other people''s lists');
reset role;
rollback;
