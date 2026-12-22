-- 086: who can comment on a post.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('pc_a@test', '{"username":"pca","display_name":"A"}'),
 ('pc_b@test', '{"username":"pcb","display_name":"B"}'),
 ('pc_c@test', '{"username":"pcc","display_name":"C"}');
select id as ua from auth.users where email='pc_a@test' \gset
select id as ub from auth.users where email='pc_b@test' \gset
select id as uc from auth.users where email='pc_c@test' \gset
select id as pa from public.profiles where username='pca' \gset
select id as pb from public.profiles where username='pcb' \gset
select id as pc from public.profiles where username='pcc' \gset
insert into public.friendships (requester, addressee, status) values (:'pb', :'pa', 'accepted');
insert into public.posts (author_id, body) values (:'pa', 'hello') returning id as post \gset
insert into public.posts (author_id, body) values (:'pb', 'b post') returning id as bpost \gset
insert into public.posts (author_id, body) values (:'pa', 'two') returning id as p2 \gset
insert into public.posts (author_id, body) values (:'pa', 'three') returning id as p3 \gset
insert into public.posts (author_id, body) values (:'pa', 'four') returning id as p4 \gset
set local role authenticated;

-- C (a stranger) can comment by default
set local request.jwt.claim.sub = :'uc';
insert into public.comments (post_id, author_id, body) values (:post, :'pc', 'hi from c');
select test.expect_error(format('select public.set_post_comments(%s, ''off'')', :post), 'not_allowed');

-- A limits comments to friends
set local request.jwt.claim.sub = :'ua';
select public.set_post_comments(:post, 'friends');
select test.expect_error(format('select public.set_post_comments(%s, ''nobody'')', :post), 'bad_choice');
set local request.jwt.claim.sub = :'uc';
select test.expect_error(format('insert into public.comments (post_id, author_id, body) values (%s, %L, ''again'')', :post, :'pc'), 'row-level security');
set local request.jwt.claim.sub = :'ub';
insert into public.comments (post_id, author_id, body) values (:post, :'pb', 'friend comment');

-- off: only A
set local request.jwt.claim.sub = :'ua';
select public.set_post_comments(:post, 'off');
insert into public.comments (post_id, author_id, body) values (:post, :'pa', 'my own');
set local request.jwt.claim.sub = :'ub';
select test.expect_error(format('insert into public.comments (post_id, author_id, body) values (%s, %L, ''x'')', :post, :'pb'), 'row-level security');
select test.ok((select who_can_comment from public.posts where id = :post) = 'off', 'B can read the setting');

rollback;
