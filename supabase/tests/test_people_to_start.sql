-- Update 184: people to follow for somebody new.
\set ON_ERROR_STOP on
\echo 'People to start with (184)'
begin;
insert into auth.users (email, raw_user_meta_data) select 'st' || n || '@test', json_build_object('username', 'starter' || n, 'display_name', 'S' || n)::jsonb from generate_series(1, 9) n;
create temp table w as select p.id, right(p.username, 1)::int n from public.profiles p where p.username ~ '^starter\d$';
grant select on w to authenticated;
update public.profiles p set avatar_url = 'https://x.supabase.co/storage/v1/object/public/photos/' || p.id || '/a.jpg' from w where w.id = p.id and w.n <> 4;
-- 2 posts; 3 posted once; 4 has no picture; 5 stopped weeks ago; 6 is private; 7 writes for friends only; 8 is blocked; 9 follows them
insert into public.posts(author_id, body, audience, created_at) select w.id, 'x', case when w.n = 7 then 'friends' else 'public' end, now() - case when w.n = 5 then interval '12 days' else interval '1 day' end
  from w, generate_series(1, 2) k where w.n between 2 and 8 and (w.n <> 3 or k = 1);
update public.profiles set is_private = true where id = (select id from w where n = 6);
insert into public.blocks(blocker, blocked) select a.id, b.id from w a, w b where a.n = 8 and b.n = 1;
insert into public.follows(follower, followee, status) select a.id, b.id, 'accepted' from w a, w b where a.n = 9 and b.n = 1;
select id as u from auth.users where email = 'st1@test' \gset
set local role authenticated; set local request.jwt.claim.sub = :'u';
create temp view v as select s.reason, w.n, s.place from public.people_to_start(30) with ordinality s(id, username, display_name, avatar_url, verified, is_private, reason, reason_name, mutual_count, place) join w on w.id = s.id;
select test.ok((select reason = 'follows_you' and place = 1 from v where n = 9), 'who they know comes first');
select test.ok((select array_agg(n order by n) = '{2,9}' from v), 'then only people who post for everyone, lately, with a picture, and nobody blocked or private');
select public.send_friend_request(id) from w where n = 2;
select test.ok(not exists (select from v where n = 2), 'followed: gone from the list');
reset role; select test.ok(not has_function_privilege('anon', 'public.people_to_start(int)', 'execute'), 'not without an account');
rollback;
