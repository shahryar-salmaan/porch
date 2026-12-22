-- 083: editing a post keeps the earlier text; it follows the post's privacy and can't be changed.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('eh_a@test', '{"username":"eha","display_name":"A"}'),
 ('eh_b@test', '{"username":"ehb","display_name":"B"}');
select id as ua from auth.users where email='eh_a@test' \gset
select id as ub from auth.users where email='eh_b@test' \gset
select id as pa from public.profiles where username='eha' \gset
insert into public.posts (author_id, body) values (:'pa', 'first') returning id as post \gset
insert into public.posts (author_id, body, audience) values (:'pa', 'secret one', 'only_me') returning id as secret \gset
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
update public.posts set body = 'second' where id = :post;
update public.posts set body = 'third' where id = :post;
update public.posts set body = 'secret two' where id = :secret;
select test.ok((select array_agg(body order by id) from public.post_edits where post_id = :post) = array['first','second'], 'A: the two earlier versions are kept, oldest first');
select test.expect_error($$insert into public.post_edits (post_id, body) values (1, 'fake')$$, 'permission denied');
select test.expect_error($$delete from public.post_edits$$, 'permission denied');
set local request.jwt.claim.sub = :'ub';
select test.ok((select count(*) from public.post_edits where post_id = :post) = 2, 'B: sees the history of a public post');
select test.ok(not exists (select 1 from public.post_edits where post_id = :secret), 'B: no history of an only-me post');
reset role;
select test.ok(not has_table_privilege('anon', 'public.post_edits', 'select'), 'signed-out visitors see nothing');
delete from public.posts where id = :post;
select test.ok(not exists (select 1 from public.post_edits where post_id = :post), 'deleting the post deletes its history');
rollback;
