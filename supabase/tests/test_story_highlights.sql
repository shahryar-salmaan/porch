-- 061: story highlights keep each story's audience after the 24 hours.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
-- bob is friends with alice only; nobody blocks anybody
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') and blocked in (:'p_bob', :'p_alice', :'p_carol');
delete from public.friendships where :'p_bob' in (requester, addressee) and (:'p_alice' in (requester, addressee) or :'p_carol' in (requester, addressee));
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
update public.profiles set is_private = false where id = :'p_bob';
-- two old (expired) stories and one of alice's
insert into public.stories (profile_id, text_body, audience, expires_at) values (:'p_bob', 'Public one', 'everyone', now() - interval '3 days') returning id as s_public \gset
insert into public.stories (profile_id, text_body, audience, expires_at) values (:'p_bob', 'Friends one', 'friends', now() - interval '3 days') returning id as s_friends \gset
insert into public.stories (profile_id, text_body, audience) values (:'p_alice', 'Not yours', 'everyone') returning id as s_alice \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.story_highlights (profile_id, title) values (public.me(), 'Trip') returning id as h \gset
insert into public.story_highlight_items (highlight_id, story_id) values (:h, :s_public), (:h, :s_friends);
select test.expect_error(format('insert into public.story_highlight_items (highlight_id, story_id) values (%s, %s)', :h, :s_alice), 'row-level security');
select test.ok((select count(*) from public.highlight_stories(:h)) = 2, 'the owner sees both');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select count(*) from public.highlight_stories(:h)) = 2, 'a friend sees both, after the 24 hours');
select test.ok((select story_count from public.profile_highlights(:'p_bob') where id = :h) = 2, 'the profile shows it with 2 stories');
select test.expect_error(format('insert into public.story_highlight_items (highlight_id, story_id) values (%s, %s)', :h, :s_alice), 'row-level security');
select test.ok(not exists (select 1 from public.story_highlights where id = :h), 'highlights are read through the functions only');

select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select array_agg(id) from public.highlight_stories(:h)) = array[:s_public]::bigint[], 'a stranger sees only the public story');

reset role;
insert into public.blocks (blocker, blocked) values (:'p_bob', :'p_carol');
set role authenticated;
select test.ok(not exists (select 1 from public.profile_highlights(:'p_bob')), 'blocked people see no highlights');
reset role;
rollback;
