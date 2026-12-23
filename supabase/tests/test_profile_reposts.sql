-- 099: a profile's reposts: newest first, with who reposted, and never a post the reader may not see.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
delete from public.blocks where blocker in (:'p_alice', :'p_bob') and blocked in (:'p_alice', :'p_bob');
delete from public.reposts where profile_id = :'p_bob';
insert into public.posts (author_id, body, audience) values (:'p_bob', 'older', 'public') returning id as older \gset
insert into public.posts (author_id, body, audience) values (:'p_bob', 'newer', 'public') returning id as newer \gset
insert into public.posts (author_id, body, audience) values (:'p_bob', 'made private later', 'only_me') returning id as secret \gset
insert into public.reposts (post_id, profile_id, created_at) values
  (:older, :'p_bob', now() - interval '2 hours'), (:newer, :'p_bob', now() - interval '1 hour'), (:secret, :'p_bob', now());
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(jsonb_path_query_array(public.profile_reposts(:'p_bob'), '$[*].body') = '["newer", "older"]', 'newest first, without the private one');
select test.ok(public.profile_reposts(:'p_bob')->0->'reposter'->>'username' = 'bob', 'with who reposted');
select test.ok(jsonb_array_length(public.profile_reposts(:'p_bob', 1)) = 1, 'the limit holds');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(jsonb_array_length(public.profile_reposts(:'p_bob')) = 3, 'the writer sees all three');
reset role;
insert into public.blocks (blocker, blocked) values (:'p_bob', :'p_alice');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.profile_reposts(:'p_bob') = '[]', 'nothing once blocked');
rollback;
