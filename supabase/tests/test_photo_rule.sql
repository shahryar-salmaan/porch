-- The rule for opening chat photos, and the newest post (113). test_photo_galleries.sql tests who may open what.
\set ON_ERROR_STOP on
\echo 'chat photos: only the right chat is searched (113)'
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as c from public.profiles where username = 'carol' \gset
insert into storage.objects(bucket_id, name) values ('chat-media', :'c' || '/not-a-chat/x.jpg'), ('chat-media', 'loose.jpg'),
  ('chat-media', :'c' || '/' || upper(gen_random_uuid()::text) || '/x.jpg');
set local role authenticated;
set local request.jwt.claim.sub = :'bob';
select test.ok((select count(*) from storage.objects where bucket_id = 'chat-media' and (name = 'loose.jpg' or name like :'c' || '%')) = 0, 'odd names are refused, not an error');
set local request.jwt.claim.sub = :'carol';
select test.ok((select count(*) from storage.objects where bucket_id = 'chat-media' and name like :'c' || '%/x.jpg') = 2, 'your own uploads open');
set local enable_seqscan = off;
create function pg_temp.plan() returns text language plpgsql as $$ declare r record; o text := ''; begin
  for r in execute 'explain (costs off) select id from public.posts order by id desc nulls last limit 1' loop o := o || r."QUERY PLAN"; end loop; return o; end $$;
select test.ok(pg_temp.plan() like '%posts_newest_idx%' and pg_temp.plan() not like '%Sort%', 'the newest post is found without reading them all');
rollback;
