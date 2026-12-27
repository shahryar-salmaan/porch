-- A deterministic feed with both directions of friendship, an unfollowed
-- friend, a plain follow, a private post and a real poll. Test database only.
\set ON_ERROR_STOP on
begin;
insert into auth.users(email, raw_user_meta_data)
select 'feed167' || n || '@test', jsonb_build_object('username','feed167'||n,'display_name','Reader '||n)
from generate_series(1,5) n;
select id as uid from auth.users where email='feed1671@test' \gset
select id as viewer from public.profiles where username='feed1671' \gset
select id as author from public.profiles where username='feed1672' \gset
delete from public.posts;
delete from public.follows where follower=:'viewer';
insert into public.follows(follower,followee,status)
select :'viewer',id,'accepted' from public.profiles where username in ('feed1672','feed1673','feed1675');
-- One-way follows clear friendship rows. Seed the legacy cases afterwards.
insert into public.friendships(requester,addressee,status)
select case when username='feed1672' then :'viewer'::uuid else id end,
       case when username='feed1672' then id else :'viewer'::uuid end,'accepted'
from public.profiles where username in ('feed1672','feed1673','feed1674');
select test.ok((select count(*)=3 from public.friendships where :'viewer' in (requester,addressee) and status='accepted'), 'fixture has three accepted friendships');
insert into public.posts(author_id,body,created_at)
select id,username,now()-interval '1 hour' from public.profiles
where username in ('feed1672','feed1673','feed1674','feed1675');
insert into public.posts(author_id,body,audience) values (:'author','secret167','only_me');
select id as pid from public.posts where body='feed1672' \gset
insert into public.post_polls(post_id,options,ends_at)
values (:pid,array['yes','no'],now()+interval '1 day');
insert into public.poll_votes(post_id,profile_id,choice) values (:pid,:'viewer',1);
set local role authenticated;
set local request.jwt.claim.sub = :'uid';
create temporary table page167 on commit drop as
select e from jsonb_array_elements(public.feed_posts_with_photos('for_you','infinity',50)) e;
select test.ok((select count(*)=3 and count(distinct e->>'id')=3
  and bool_and(e->>'body' in ('feed1672','feed1673','feed1675')) from page167),
  'For You excludes private posts and unfollowed friends, without duplicate rows');
select test.ok((select count(*)=1 from page167 where e->>'body'='feed1672'
  and e->'poll'=public.poll_view(:pid) and e->'poll'->>'mine'='1'),
  'poll result includes this viewer vote');
select test.ok((select count(*)=2 from page167 where e->'poll'='null'::jsonb),
  'non-polls retain an explicit JSON null');
select test.ok((select min((e->>'score')::float8) filter(where e->>'body' in ('feed1672','feed1673'))
  > max((e->>'score')::float8) filter(where e->>'body'='feed1675') from page167),
  'accepted friends in either direction rank ahead of an otherwise equal follow');
select test.ok(jsonb_array_length(public.feed_posts_with_photos('friends',null,50))=2
  and jsonb_array_length(public.feed_posts_with_photos('following',null,50))=3,
  'friends and following keep their audiences');
rollback;
