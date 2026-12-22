-- 056: polls in posts.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.posts (author_id, body) values (public.me(), 'Best snack?') returning id as poll_post \gset
insert into public.posts (author_id, body, audience) values (public.me(), 'Secret poll', 'only_me') returning id as secret_post \gset
select public.add_poll(:poll_post, array['Singara', ' singara ', 'Fuchka', ''], 2);
select public.add_poll(:secret_post, array['Yes', 'No'], 1);
select test.ok((public.poll_view(:poll_post)->'options') = '["Singara", "Fuchka"]'::jsonb, 'empty and repeated choices are dropped');
select test.expect_error(format('select public.add_poll(%s, array[''a'',''b''], 1)', :secret_post), 'already has a poll');
insert into public.posts (author_id, body) values (public.me(), 'One choice?') returning id as one_post \gset
select test.expect_error(format('select public.add_poll(%s, array[''only one'', ''Only One''], 1)', :one_post), '2 to [46]');

select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format('select public.add_poll(%s, array[''a'',''b''], 1)', :poll_post), 'Post not found');
select test.ok((public.vote_poll(:poll_post, 1)->>'mine')::int = 1, 'a vote is counted');
select test.ok((public.vote_poll(:poll_post, 0)->'counts') = '[1, 0]'::jsonb, 'changing your vote moves it');
select test.ok(public.poll_view(:secret_post) is null, 'a poll on a post you cannot see stays hidden');
select test.expect_error(format('select public.vote_poll(%s, 0)', :secret_post), 'Post not found');
select test.expect_error(format('select public.vote_poll(%s, 5)', :poll_post), 'Not a choice');
select test.ok((select count(*) from public.poll_votes) = 1 and not exists (select 1 from public.poll_votes where profile_id <> public.me()), 'you can read only your own vote');

select set_config('request.jwt.claim.sub', :'alice', false);
select public.vote_poll(:poll_post, 1);
select test.ok((public.poll_view(:poll_post)->>'total')::int = 2 and (public.poll_view(:poll_post)->'counts') = '[1, 1]'::jsonb, 'counts add up');
select test.ok((public.vote_poll(:poll_post, null)->>'mine') is null, 'a vote can be taken back');
select test.ok((public.feed_posts_with_photos(p_post := :poll_post, p_limit := 1)->0->'poll'->>'total')::int = 1, 'the feed carries the poll');

reset role;
update public.post_polls set ends_at = now() - interval '1 minute' where post_id = :poll_post;
set role authenticated;
select test.expect_error(format('select public.vote_poll(%s, 0)', :poll_post), 'has ended');
reset role;
rollback;
