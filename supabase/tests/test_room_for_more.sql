-- Update 124: feeds look at a short list of posts; nobody may read or run the helpers, and nothing private slips in.
\set ON_ERROR_STOP on
\echo 'Room for more (124)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('ra@test', '{"username":"roomauthor","display_name":"A"}'), ('rb@test', '{"username":"roomreader","display_name":"R"}');
select id as a from public.profiles where username='roomauthor' \gset
select id as r from public.profiles where username='roomreader' \gset
select id as ru from auth.users where email='rb@test' \gset
delete from public.posts;
insert into public.posts(author_id,body,created_at) select :'a','post '||g, now()-g*interval '1 minute' from generate_series(1,60) g;
insert into public.posts(author_id,body,audience,created_at) select :'a','hidden '||g,'only_me',now()-g*interval '1 second' from generate_series(1,50) g;
insert into public.posts(author_id,body,audience) values (:'a','for the reader','custom') returning id as chosen \gset
insert into public.post_audience(post_id,profile_id) values (:chosen,:'r');
insert into public.follows(follower,followee,status) values (:'r',:'a','accepted');
insert into public.likes(post_id,user_id) select id,:'r' from public.posts where body='post 7';
select public.refresh_feed_popular(), public.refresh_popular_people();
select test.ok((select count(*) from public.feed_popular) = 1, 'popular posts are worked out');
delete from public.likes;
select public.refresh_feed_popular();
select test.ok((select count(*) from public.feed_popular) = 0, 'and leave the list again');
select test.ok(not has_table_privilege('authenticated','public.feed_popular','select') and not has_table_privilege('authenticated','public.popular_people','select')
  and not has_function_privilege('authenticated','public.refresh_feed_popular()','execute') and not has_function_privilege('anon','public.refresh_popular_people()','execute'), 'nobody reads or runs the helpers');
set local role authenticated;
set local request.jwt.claim.sub = :'ru';
select test.ok((select count(*) from public.feed_posts('following', null, 20)) = 20, 'a full page, although 50 newer posts are not for you');
select test.ok((select count(*) from public.feed_posts('following', null, 50, null, null, null, 50)) = 11, 'and the rest on the next page');
select test.ok((select count(*) from public.feed_posts('for_you', null, 50, :'a')) = 50 and not exists (select 1 from public.feed_posts('for_you', null, 50, :'a') where audience = 'only_me'), 'a profile too');
select test.ok(exists (select 1 from public.feed_posts('for_you', 'infinity', 50) where id = :chosen), 'a post for chosen people reaches them in For You');
select test.ok(not exists (select 1 from public.feed_posts('for_you', 'infinity', 50) where audience = 'only_me'), 'nothing private in For You');
rollback;
