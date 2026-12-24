-- "New comments since you saw this" only for comments you haven't seen (126).
\set ON_ERROR_STOP on
\echo 'For You: only new comments (126)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('na@test', '{"username":"newsauthor","display_name":"A"}'), ('nb@test', '{"username":"newsreader","display_name":"R"}'),
 ('nc@test', '{"username":"newstalker","display_name":"T"}');
select id as a from public.profiles where username='newsauthor' \gset
select id as r from public.profiles where username='newsreader' \gset
select id as c from public.profiles where username='newstalker' \gset
select id as ru from auth.users where email='nb@test' \gset
delete from public.posts;
insert into public.follows(follower,followee,status) values (:'r',:'c','accepted');
insert into public.posts(author_id,body,created_at) values (:'a','Nice app',now()-interval '30 hours') returning id as p \gset
create function pg_temp.back(p bigint) returns boolean language sql as
 $$ select (e->>'back')::boolean from jsonb_array_elements(public.feed_posts_with_photos('for_you', 'infinity', 50)) e where (e->>'id')::bigint = p $$;
create function pg_temp.top(p bigint) returns boolean language sql as $$ select score > -5000 from public.feed_posts('for_you', 'infinity', 50) where id = p $$;

-- the friend wrote 40 minutes ago, you read it and answered 30 minutes ago; the feed loads just as "seen" is reported
insert into public.comments(post_id,author_id,body,created_at) values (:p,:'c','hi',now()-interval '40 minutes'), (:p,:'r','thanks',now()-interval '30 minutes');
insert into public.post_views(profile_id,post_id,first_seen,prev_seen,last_seen,views) values (:'r',:p,now()-interval '50 minutes',now()-interval '20 minutes',now(),1);
set local role authenticated; set local request.jwt.claim.sub = :'ru';
select test.ok(not pg_temp.back(:p) and not pg_temp.top(:p), 'a comment you read and answered is not new');
reset role;
update public.post_views set prev_seen = null, first_seen = now()-interval '20 hours';
set local role authenticated;
select test.ok(not pg_temp.back(:p) and not pg_temp.top(:p), 'answering is enough, even if the feed did not note when you saw it');
reset role;
update public.post_views set last_seen = now()-interval '20 hours';
set local role authenticated;
select test.ok(not pg_temp.back(:p) and not pg_temp.top(:p), 'the same when you answered from a notification');
reset role;
insert into public.comments(post_id,author_id,body,created_at) values (:p,:'c','one more thing',now()-interval '5 minutes');
set local role authenticated;
select test.ok(pg_temp.back(:p) and pg_temp.top(:p), 'a reply after yours is new');
reset role;
update public.post_views set prev_seen = now()-interval '20 hours', last_seen = now();
set local role authenticated;
select test.ok(pg_temp.back(:p) and pg_temp.top(:p), 'and stays while you scroll past it');
reset role;
update public.post_views set prev_seen = now()-interval '1 minute', last_seen = now();
set local role authenticated;
select test.ok(not pg_temp.back(:p) and not pg_temp.top(:p), 'next time you have seen it');
rollback;
