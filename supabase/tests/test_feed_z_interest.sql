-- Interested / Not interested (112). Run after test_core.sql (test.ok).
\set ON_ERROR_STOP on
\echo 'For You: interested, not interested (112)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('ia@test', '{"username":"intreader","display_name":"R"}'), ('ib@test', '{"username":"intliked","display_name":"L"}'),
 ('ic@test', '{"username":"intbored","display_name":"B"}'), ('id@test', '{"username":"intfan","display_name":"F"}'), ('ie@test', '{"username":"intfan2","display_name":"G"}');
select id as r from public.profiles where username='intreader' \gset
select id as l from public.profiles where username='intliked' \gset
select id as b from public.profiles where username='intbored' \gset
select id as ru from auth.users where email='ia@test' \gset
select id as lu from auth.users where email='ib@test' \gset
delete from public.posts;
-- the same age and reactions, so only the answers make a difference
insert into public.posts(author_id,body,created_at) select a, 'post ' || n, now() - interval '80 hours' - n * interval '1 minute' from (values (:'l'::uuid), (:'b'::uuid)) x(a), generate_series(1, 4) n;
insert into public.likes(post_id,user_id,created_at) select p.id, f.id, now() - interval '70 hours' from public.posts p, public.profiles f where f.username in ('intfan','intfan2') and p.body <> 'post 4';
insert into public.posts(author_id,body,audience) values (:'b','secret','only_me') returning id as secret \gset
select id as l1 from public.posts where author_id=:'l' and body='post 1' \gset
select id as b1 from public.posts where author_id=:'b' and body='post 1' \gset
select id as b2 from public.posts where author_id=:'b' and body='post 2' \gset
create function pg_temp.n(a uuid) returns bigint language sql as $$ select count(*) from public.feed_posts('for_you','infinity',50) where author_id = a $$;
create function pg_temp.top(a uuid) returns double precision language sql as $$ select max(score) from public.feed_posts('for_you','infinity',50) where author_id = a $$;
create function pg_temp.asks(a uuid) returns boolean language sql as $$ select bool_or((e->>'ask')::boolean) from jsonb_array_elements(public.feed_posts_with_photos('for_you','infinity',50)) e where (e->>'author_id')::uuid = a $$;
set local role authenticated;
set local request.jwt.claim.sub = :'ru';
select test.ok(pg_temp.n(:'l') = 3 and pg_temp.n(:'b') = 3 and pg_temp.asks(:'l') and pg_temp.asks(:'b'), 'nothing said yet: three each, and either may be asked about');
select pg_temp.top(:'l') as was \gset
select public.set_feed_interest(:l1, 1), public.set_feed_interest(:b1, -1);
select test.ok(pg_temp.n(:'l') = 4 and pg_temp.top(:'l') > :was, 'interested: higher, and posts that had not earned a place too');
select test.ok(pg_temp.n(:'b') = 2 and pg_temp.top(:'b') < pg_temp.top(:'l') / 3, 'not interested: that post is gone, the others sink');
select test.ok(not pg_temp.asks(:'l') and not pg_temp.asks(:'b'), 'not asked again about the same person');
select test.ok(exists (select from public.feed_posts(p_author => :'b') where id = :b1), 'the profile still shows it');
select public.set_feed_interest(:b2, -1);
select test.ok(pg_temp.n(:'b') = 0, 'said twice about someone you do not follow: gone from For You');
insert into public.follows(follower, followee) values (:'r', :'b');
select test.ok(pg_temp.n(:'b') > 0, 'but following them wins');
delete from public.follows where follower = :'r' and followee = :'b';
select public.set_feed_interest(:b1, null), public.set_feed_interest(:b2, null), public.set_feed_interest(:l1, 0);
select test.ok((select count(*) = 1 and bool_and(value = 0) from public.feed_interest) and pg_temp.top(:'l') = :was, 'taken back and closed: as if nothing was said');
do $$ begin perform public.set_feed_interest((select max(id) from public.posts where false), 1); raise exception 'no'; exception when no_data_found then null; end $$;
\set ON_ERROR_STOP off
savepoint a; select public.set_feed_interest(:secret, 1); \set refused :ERROR
rollback to a; savepoint a; insert into public.feed_interest values (:'r', :b1, :'b', 1); \set direct :ERROR
rollback to a;
\set ON_ERROR_STOP on
select test.ok(:'refused' and :'direct', 'not about a post you cannot see, and not by writing to the table');
set local request.jwt.claim.sub = :'lu';
select test.ok(not exists (select from public.feed_interest), 'the other person never sees an answer');
rollback;
