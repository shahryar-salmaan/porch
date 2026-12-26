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
-- 149: quotes stand among them, as the person's own post (no reposter), only once, and by the same privacy rules
reset role;
insert into public.posts (author_id, body, audience, quote_of, created_at) values (:'p_bob', 'a quote', 'public', :older, now() - interval '30 minutes') returning id as quote \gset
insert into public.posts (author_id, body, audience, quote_of) values (:'p_bob', 'a private quote', 'only_me', :older);
insert into public.posts (author_id, body, audience, quote_of, hidden_from_profile) values (:'p_bob', 'a hidden quote', 'public', :older, true);
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(jsonb_path_query_array(public.profile_reposts(:'p_bob'), '$[*].body') = '["a quote", "newer", "older"]', 'quotes are there too, not private or hidden ones');
select test.ok(not (public.profile_reposts(:'p_bob')->0 ? 'reposter') and public.profile_reposts(:'p_bob')->1 ? 'reposter', 'a quote has no reposter');
select test.ok(jsonb_array_length(public.profile_reposts(:'p_bob', 2)) = 2, 'the limit counts both kinds');
reset role;
insert into public.reposts (post_id, profile_id, created_at) values (:quote, :'p_bob', now() - interval '10 minutes');
set role authenticated;
select test.ok((select count(*) from jsonb_array_elements(public.profile_reposts(:'p_bob')) r where (r->>'id')::bigint = :quote) = 1, 'your own quote, reposted: once');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(jsonb_array_length(public.profile_reposts(:'p_bob')) = 5, 'the writer sees the private ones too');
reset role;
insert into public.blocks (blocker, blocked) values (:'p_bob', :'p_alice');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.profile_reposts(:'p_bob') = '[]', 'nothing once blocked');
rollback;
