-- 150: a post in a story: only what everyone can see, and gone with the post.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') or blocked in (:'p_bob', :'p_alice');
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
update public.profiles set is_private = false where id = :'p_alice';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.posts (author_id, body, audience) values (public.me(), 'For everyone', 'public') returning id as open \gset
insert into public.posts (author_id, body, audience) values (public.me(), 'For friends', 'friends') returning id as closed \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.can_put_in_story(:open) and not public.can_put_in_story(:closed) and not public.can_put_in_story(-5), 'only public posts');
insert into public.stories (profile_id, text_body, audience, post_id) values (public.me(), 'Look', 'friends', :open) returning id as s \gset
select test.expect_error(format('insert into public.stories (profile_id, text_body, post_id) values (public.me(), %L, %s)', 'Look', :closed), 'post_not_for_story');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select post_id = :open from public.stories where id = :s), 'the story knows its post');
reset role; update public.profiles set is_private = true where id = :'p_alice'; set role authenticated;
select test.ok(public.can_put_in_story(:open), 'your own, also when your profile is private');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not public.can_put_in_story(:open), 'not from a private profile, even a friend''s');
select set_config('request.jwt.claim.sub', :'alice', false);
delete from public.posts where id = :open;
reset role;
select test.ok(not exists (select 1 from public.stories where id = :s), 'the story goes with the post');
rollback;
