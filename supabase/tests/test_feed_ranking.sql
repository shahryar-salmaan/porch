-- Run after test_core.sql (test.ok). Freeze now() across all score comparisons.
\set ON_ERROR_STOP on
\echo 'For You: accepted follows, self-reposts and deliberate unfollows (#5, #58)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('writer@test', '{"username":"feedwriter","display_name":"Writer"}'),
 ('reader@test', '{"username":"feedreader","display_name":"Reader"}'),
 ('scout@test',  '{"username":"feedscout","display_name":"Scout"}'),
 ('fan@test',    '{"username":"feedfan","display_name":"Fan"}');
select id as writer from auth.users where email='writer@test' \gset
select id as reader from auth.users where email='reader@test' \gset
select id as scout from auth.users where email='scout@test' \gset
select id as fan from auth.users where email='fan@test' \gset
select id as author from public.profiles where username='feedwriter' \gset

-- Older than the new-post sampling window, so no random discovery.
insert into public.posts(author_id,body,created_at)
values (:'author','Test ranking',now()-interval '3 days') returning id as post \gset
set local role authenticated;
set local request.jwt.claim.sub = :'reader';
select test.ok(not exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'unfollowed stranger needs engagement for discovery');
insert into public.follows(follower,followee) values(public.me(),:'author');
select score as initial from public.feed_posts('for_you',null,50) where id=:post \gset
select test.ok(:initial > 0 and not public.are_friends(public.me(),:'author'),
  'following alone qualifies an otherwise undiscoverable post');

set local request.jwt.claim.sub = :'writer';
insert into public.reposts(post_id,profile_id) values(:post,public.me());
set local request.jwt.claim.sub = :'reader';
select test.ok((select score = :initial::double precision and repost_count = 1
  from public.feed_posts('for_you',null,50) where id=:post),
  'self-repost counts for display without boosting rank');

set local request.jwt.claim.sub = :'fan';
insert into public.likes(post_id,user_id) values(:post,public.me());
set local request.jwt.claim.sub = :'scout';
select test.ok(not exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'one like and a self-repost do not meet the discovery threshold');
set local request.jwt.claim.sub = :'reader';
select score as liked from public.feed_posts('for_you',null,50) where id=:post \gset
set local request.jwt.claim.sub = :'fan';
insert into public.reposts(post_id,profile_id) values(:post,public.me());
set local request.jwt.claim.sub = :'scout';
select test.ok(exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'one like and another profile’s repost qualify for discovery');
set local request.jwt.claim.sub = :'reader';
select test.ok((select score > :liked::double precision and repost_count = 2
  from public.feed_posts('for_you',null,50) where id=:post),
  'another profile’s repost increases the score');
delete from public.follows where follower=public.me() and followee=:'author';
select test.ok(not exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'deliberate unfollow wins even when the post qualifies for discovery');
insert into public.follows(follower,followee) values(public.me(),:'author');
select test.ok(exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'following again clears the exclusion');
rollback;
