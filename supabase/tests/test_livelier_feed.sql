-- Update 183: one comment or a heart under a post.
\set ON_ERROR_STOP on
\echo 'A livelier feed (183)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('la@test', '{"username":"liveauthor","display_name":"Author"}'), ('lb@test', '{"username":"livereader","display_name":"Reader"}'),
 ('lc@test', '{"username":"livefriend","display_name":"Friend"}'), ('ld@test', '{"username":"livestranger","display_name":"Stranger"}');
select id as a from public.profiles where username='liveauthor' \gset
select id as r from public.profiles where username='livereader' \gset
select id as c from public.profiles where username='livefriend' \gset
select id as s from public.profiles where username='livestranger' \gset
select id as ru from auth.users where email='lb@test' \gset
delete from public.posts;
insert into public.follows(follower,followee,status) values (:'r',:'c','accepted');
insert into public.posts(author_id,body,created_at) values (:'a','talked about',now()-interval '5 hours') returning id as talk \gset
insert into public.posts(author_id,body,created_at) values (:'a','liked',now()-interval '6 hours') returning id as liked \gset
insert into public.posts(author_id,body,created_at) values (:'s','quiet and old',now()-interval '200 hours') returning id as quiet \gset
insert into public.posts(author_id,body,created_at) values (:'s','seen',now()-interval '20 hours') returning id as seen \gset
insert into public.likes(post_id,user_id) values (:talk,:'c'), (:talk,:'s'), (:liked,:'c'), (:liked,:'s'), (:seen,:'a'), (:seen,:'c');
insert into public.post_views(profile_id,post_id,first_seen,last_seen,views) values (:'r',:seen,now()-interval '9 hours',now()-interval '9 hours',1);
insert into public.comments(post_id,author_id,body,created_at) values (:talk,:'c',E'from a\n friend',now()-interval '3 hours') returning id as friendly \gset
insert into public.comments(post_id,author_id,body,created_at) values (:talk,:'s','from a stranger',now()-interval '1 hour'), (:talk,:'a','my own post',now()-interval '1 hour');
create function pg_temp.of(p bigint, k text) returns jsonb language sql as
 $$ select e->k from jsonb_array_elements(public.feed_posts_with_photos('for_you', 'infinity', 50)) e where (e->>'id')::bigint = p $$;
set local role authenticated;
set local request.jwt.claim.sub = :'ru';
select test.ok(pg_temp.of(:talk,'peek')->>'text' = 'from a friend' and pg_temp.of(:talk,'peek')->>'name' = 'Friend', 'a comment by someone you follow comes first, on one line');
select test.ok(pg_temp.of(:talk,'liked_by') is null, 'one line, never two');
select test.ok(pg_temp.of(:liked,'liked_by')->>'display_name' = 'Friend' and pg_temp.of(:liked,'peek') is null, 'no comments: who you follow that liked it');
select test.ok(pg_temp.of(:quiet,'liked_by') is null and pg_temp.of(:quiet,'peek') is null, 'nothing to say: nothing there');
select test.ok(pg_temp.of(:talk,'few_followed') = 'true', 'follows few people');
select test.ok(not (public.feed_posts_with_photos(p_post => :talk)->0 ? 'peek') and not (public.feed_posts_with_photos(p_author => :'a')->0 ? 'peek'), 'not on the post itself or a profile');
select test.ok((select bool_or(e ? 'liked_by') from jsonb_array_elements(public.feed_posts_with_photos('following', null, 50)) e) is not true, 'Following: only the people there');
reset role;
insert into public.blocks(blocker,blocked) values (:'c',:'r');
set local role authenticated;
select test.ok(pg_temp.of(:talk,'peek')->>'text' = 'from a stranger' and pg_temp.of(:liked,'liked_by') is null, 'blocked: neither their words nor their name');
reset role;
insert into public.feed_snoozes(viewer,author,until) values (:'r',:'s',now()+interval '1 day');
set local role authenticated;
select test.ok(pg_temp.of(:talk,'peek') is null, 'snoozed people are quiet here too; never the author''s own');
reset role;
rollback;
