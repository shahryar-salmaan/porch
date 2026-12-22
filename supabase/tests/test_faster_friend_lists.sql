-- 082: the friends list shows friends, incoming and outgoing requests, and hides blocked people.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('fl_a@test', '{"username":"fla","display_name":"A"}'),
 ('fl_b@test', '{"username":"flb","display_name":"B"}'),
 ('fl_c@test', '{"username":"flc","display_name":"C"}'),
 ('fl_d@test', '{"username":"fld","display_name":"D"}');
select id as ua from auth.users where email='fl_a@test' \gset
select id as ub from auth.users where email='fl_b@test' \gset
select id as pa from public.profiles where username='fla' \gset
select id as pb from public.profiles where username='flb' \gset
select id as pc from public.profiles where username='flc' \gset
select id as pd from public.profiles where username='fld' \gset
insert into public.friendships (requester, addressee, status) values
 (:'pa', :'pb', 'accepted'), (:'pc', :'pa', 'pending'), (:'pa', :'pd', 'pending');
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
select test.ok((select relation from public.friend_lists() where id = :'pb') = 'friends', 'A: B is a friend');
select test.ok((select relation from public.friend_lists() where id = :'pc') = 'incoming', 'A: C asked A');
select test.ok((select relation from public.friend_lists() where id = :'pd') = 'outgoing', 'A: A asked D');
select test.ok((select count(*) from public.friend_lists()) = 3, 'A: three rows, no one else');
set local request.jwt.claim.sub = :'ub';
select test.ok((select count(*) from public.friend_lists() where id = :'pa' and relation = 'friends') = 1, 'B: A is a friend');
reset role;
insert into public.blocks (blocker, blocked) values (:'pd', :'pa');
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
select test.ok(not exists (select 1 from public.friend_lists() where id = :'pd'), 'A: D, who blocked A, is hidden');
select test.ok(not has_function_privilege('anon', 'public.friend_lists()', 'execute'), 'not for signed-out visitors');
rollback;
