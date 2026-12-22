-- 087: hidden posts and snoozed people leave the feeds, not profiles or the post page.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('hs_a@test', '{"username":"hsa","display_name":"A"}'),
 ('hs_b@test', '{"username":"hsb","display_name":"B"}');
select id as ua from auth.users where email='hs_a@test' \gset
select id as ub from auth.users where email='hs_b@test' \gset
select id as pa from public.profiles where username='hsa' \gset
select id as pb from public.profiles where username='hsb' \gset
insert into public.follows (follower, followee, status) values (:'pa', :'pb', 'accepted') on conflict do nothing;
insert into public.posts (author_id, body) values (:'pb', 'one') returning id as p1 \gset
insert into public.posts (author_id, body) values (:'pb', 'two') returning id as p2 \gset
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
select test.ok((select count(*) from public.feed_posts('following') where id in (:p1, :p2)) = 2, 'both in Following');
insert into public.feed_hides (viewer, post_id) values (:'pa', :p1);
select test.ok((select count(*) from public.feed_posts('following') where id in (:p1, :p2)) = 1, 'hidden post left the feed');
select test.ok(exists (select 1 from public.feed_posts(p_post => :p1)), 'still opens on its own page');
insert into public.feed_snoozes (viewer, author, until) values (:'pa', :'pb', now() + interval '30 days');
select test.ok((select count(*) from public.feed_posts('following') where id in (:p1, :p2)) = 0, 'snoozed person left the feed');
select test.ok((select count(*) from public.feed_posts(p_author => :'pb') where id in (:p1, :p2)) = 2, 'their profile still shows both');
select test.expect_error(format('insert into public.feed_snoozes (viewer, author, until) values (%L, %L, now() + interval ''1 year'') on conflict (viewer, author) do update set until = excluded.until', :'pa', :'pb'), 'row-level security');
delete from public.feed_snoozes where viewer = :'pa';
select test.ok((select count(*) from public.feed_posts('following') where id in (:p1, :p2)) = 1, 'snooze undone');
set local request.jwt.claim.sub = :'ub';
select test.ok(not exists (select 1 from public.feed_hides), 'B cannot see what A hid');
select test.expect_error(format('insert into public.feed_hides (viewer, post_id) values (%L, %s)', :'pa', :p2), 'row-level security');
rollback;
