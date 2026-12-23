-- For You after updates 110 and 112: new posts first, seen ones under the line, back only with news.
\set ON_ERROR_STOP on
\echo 'For You: seen posts (110)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('sa@test', '{"username":"seenauthor","display_name":"A"}'), ('sb@test', '{"username":"seenreader","display_name":"R"}'),
 ('sc@test', '{"username":"seentalker","display_name":"T"}'), ('sd@test', '{"username":"seenstranger","display_name":"S"}');
select id as a from public.profiles where username='seenauthor' \gset
select id as r from public.profiles where username='seenreader' \gset
select id as c from public.profiles where username='seentalker' \gset
select id as s from public.profiles where username='seenstranger' \gset
select id as ru from auth.users where email='sb@test' \gset
delete from public.posts;
insert into public.follows(follower,followee,status) values (:'r',:'a','accepted');
insert into public.posts(author_id,body,created_at) values (:'a','new one',now()-interval '20 hours') returning id as fresh \gset
insert into public.posts(author_id,body,created_at) values (:'a','seen one',now()-interval '2 hours') returning id as seen \gset
insert into public.posts(author_id,body,created_at) values (:'a','seen, talked about',now()-interval '30 hours') returning id as talked \gset
insert into public.posts(author_id,body,created_at) values (:'a','seen four times',now()-interval '30 hours') returning id as tired \gset
insert into public.posts(author_id,body,created_at) values (:'a','seen a minute ago',now()-interval '5 hours') returning id as minute \gset
insert into public.posts(author_id,body,created_at) values (:'r','mine, new',now()-interval '1 hour') returning id as mine_new \gset
insert into public.posts(author_id,body,created_at) values (:'r','mine, older',now()-interval '9 hours') returning id as mine_old \gset
insert into public.posts(author_id,body,created_at) values (:'s','stranger',now()-interval '50 hours') returning id as stranger \gset
insert into public.post_views(profile_id,post_id,first_seen,last_seen,views) values
 (:'r',:seen,now()-interval '1 hour',now()-interval '1 hour',1), (:'r',:talked,now()-interval '20 hours',now()-interval '20 hours',1),
 (:'r',:tired,now()-interval '20 hours',now()-interval '20 hours',4), (:'r',:minute,now()-interval '1 minute',now()-interval '1 minute',1);
insert into public.comments(post_id,author_id,body,created_at) values
 (:talked,:'c','one',now()-interval '3 hours');

create function pg_temp.at(p bigint, t timestamptz default 'infinity') returns bigint language sql as
 $$ select o from (select f.id, row_number() over () o from public.feed_posts('for_you', t, 50) f) x where id = p $$;
create function pg_temp.flag(p bigint, k text) returns boolean language sql as
 $$ select (e->>k)::boolean from jsonb_array_elements(public.feed_posts_with_photos('for_you', 'infinity', 50)) e where (e->>'id')::bigint = p $$;
set local role authenticated;
set local request.jwt.claim.sub = :'ru';
select test.ok(pg_temp.at(:fresh) < pg_temp.at(:stranger) and pg_temp.at(:mine_new) < pg_temp.at(:stranger), 'new posts first, then a new face');
select test.ok(pg_temp.at(:stranger) < least(pg_temp.at(:seen), pg_temp.at(:talked), pg_temp.at(:minute), pg_temp.at(:mine_old)), 'everything seen is under everything new');
select test.ok(pg_temp.at(:tired) > greatest(pg_temp.at(:seen), pg_temp.at(:talked)) and pg_temp.flag(:tired,'again'), 'a post seen on four visits goes near the end, it does not leave');
select test.ok(pg_temp.flag(:seen,'again') and not pg_temp.flag(:fresh,'again') and not pg_temp.flag(:stranger,'again') and pg_temp.flag(:mine_old,'again'), 'the app knows where the line goes');
select test.ok(pg_temp.at(:minute, null) < pg_temp.at(:stranger, null) and pg_temp.at(:seen, null) > pg_temp.at(:stranger, null), 'older apps keep their 15 minutes');

reset role;
insert into public.comments(post_id,author_id,body,created_at) values (:talked,:'c','two',now()-interval '1 hour'), (:seen,:'c','a',now()-interval '9 minutes'), (:seen,:'c','b',now()-interval '8 minutes'), (:seen,:'c','c',now()-interval '7 minutes');
set local role authenticated;
select test.ok(pg_temp.at(:talked) < pg_temp.at(:stranger) and pg_temp.flag(:talked,'back') and not pg_temp.flag(:talked,'again'), 'two new comments bring a seen post back');
select test.ok(pg_temp.at(:seen) > pg_temp.at(:stranger), 'not when you saw it an hour ago');
select test.ok(not pg_temp.flag(:fresh,'back'), 'a post you never saw is not "back"');
reset role;
update public.post_views set views = 4 where post_id = :talked;
set local role authenticated;
select test.ok(pg_temp.at(:talked) > pg_temp.at(:stranger) and not pg_temp.flag(:talked,'back'), 'and not again and again');
reset role;
update public.post_views set last_seen = now()-interval '25 hours' where post_id = :tired;
set local role authenticated;
select test.ok(pg_temp.at(:tired) > pg_temp.at(:stranger) and pg_temp.at(:tired) < pg_temp.at(:minute) and pg_temp.flag(:tired,'again'), 'a day later it is before what you just saw, still under the line');
reset role;
update public.post_views set last_seen = now(), prev_seen = now()-interval '25 hours', views = 5 where post_id = :tired;
set local role authenticated;
select test.ok(pg_temp.at(:tired, now()-interval '1 second') < pg_temp.at(:minute, now()-interval '1 second'), 'and stays there while you scroll past it');
reset role;
update public.post_views set views = 1 where post_id = :talked;

-- Scrolling: what you see and like in this visit stays where it is, so the next page neither skips nor repeats.
create temp table one as select f.id, row_number() over () o from public.feed_posts('for_you', null, 50) f where false;
grant all on one to authenticated;
set local role authenticated;
insert into one select f.id, row_number() over () from public.feed_posts('for_you', 'infinity', 3) f;
select (public.feed_posts_with_photos('for_you', 'infinity', 1)->0->>'ranked_at') as at \gset
reset role;
insert into public.post_views(profile_id,post_id,first_seen,last_seen) select :'r', o.id, clock_timestamp(), clock_timestamp() from one o join public.posts p using (id) where p.author_id <> :'r'
  on conflict (profile_id,post_id) do update set last_seen = clock_timestamp(), views = post_views.views + 1;
insert into public.likes(post_id,user_id,created_at) values (:fresh,:'r',clock_timestamp());
set local role authenticated;
select test.ok((select array_agg(id order by o) from one) @> (select array_agg(id) from public.feed_posts('for_you', :'at', 3))
  and not exists (select from public.feed_posts('for_you', :'at', 50, null, null, null, 3) f join one using (id)), 'pages hold still during a visit');
select test.ok(not exists (select from public.feed_posts('following', :'at'::timestamptz - interval '25 hours', 50) where created_at > now() - interval '25 hours'), 'Following still pages by time');
rollback;
