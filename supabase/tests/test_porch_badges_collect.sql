-- 158: who gives badges, and the ones Porch gives by itself.
begin;
insert into auth.users (email, raw_user_meta_data) select 'bc_' || i || '@test', jsonb_build_object('username', 'bcperson' || i, 'display_name', 'P' || i) from generate_series(1, 4) i;
select id as uo from auth.users where email = 'bc_1@test' \gset
select id as uv from auth.users where email = 'bc_2@test' \gset
select id as po from public.profiles where username = 'bcperson1' \gset
select id as pv from public.profiles where username = 'bcperson2' \gset
select id as p3 from public.profiles where username = 'bcperson3' \gset
select id as p4 from public.profiles where username = 'bcperson4' \gset
delete from public.staff_roles;
insert into public.staff_roles (owner_id, role) values (:'uo', 'owner'), (:'uv', 'verifier');
select test.ok((select count(*) from unnest(array['owner','admin','verifier','community']) r where 'badges.manage' = any (public.role_permissions(r))) = 1
  and 'verification.review' = any (public.role_permissions('verifier')) and 'content.boost' = any (public.role_permissions('community')) and 'announce.send' = any (public.role_permissions('admin')), 'only the owner, and the rest stayed');
set local role authenticated;
set local request.jwt.claim.sub = :'uv';
select test.expect_error(format($$select public.give_badge(%L, 'photographer', true)$$, :'p3'), 'not_allowed');
set local request.jwt.claim.sub = :'uo';
select test.expect_error(format($$select public.give_badge(%L, 'founder', true)$$, :'p3'), 'automatic_badge');
select test.expect_error(format($$select public.give_badge(%L, 'one_year', true)$$, :'p3'), 'automatic_badge');
select public.give_badge(:'p3', 'photographer', true);
select public.give_badge(:'p3', 'photographer', true);
reset role;
select test.ok((select count(*) from public.notices where profile_id = :'p3' and title = 'You got a badge: Photographer') = 1, 'told once');
select test.ok((select 'photographer' = any (badges) from public.profile_badges where id = :'p3'), 'on the profile');
set local role authenticated;
select public.set_staff_powers(:'pv', (select array_agg(x) from unnest(array['verification.review', 'badges.manage']) x));
set local request.jwt.claim.sub = :'uv';
select public.give_badge(:'p3', 'writer', true);
select test.expect_error($$select porch_private.give_automatic_badges()$$, 'permission denied');
reset role;
-- by itself
insert into porch_private.rules (key, value) select k, 2 from unnest(array['badges.likers', 'badges.followers', 'badges.talkers', 'badges.wins']) k on conflict (key) do update set value = 2;
update public.profiles set created_at = now() - interval '40 days' where id = :'p4';
insert into public.posts (author_id, body, audience) values (:'p4', 'hello', 'public') returning id as post \gset
insert into public.likes (post_id, user_id) values (:post, :'p3'), (:post, :'p4');
insert into public.game_matches (kind, x_id, o_id, board, status, winner) values ('four', :'p4', :'p3', '', 'won', :'p4'), ('four', :'pv', :'p4', '', 'won', :'p4'), ('four', :'pv', :'p4', '', 'won', :'pv');
select porch_private.give_automatic_badges();
select test.ok((select array_agg(badge_key order by badge_key) from public.badge_awards where profile_id = :'p4') = array['game_master', 'one_month'], 'one like short of well liked, their own does not count');
insert into public.likes (post_id, user_id) values (:post, :'pv');
insert into public.follows (follower, followee, status) values (:'p3', :'p4', 'accepted') on conflict do nothing;
select porch_private.give_automatic_badges();
select test.ok(exists (select 1 from public.badge_awards where profile_id = :'p4' and badge_key = 'well_liked') and not exists (select 1 from public.badge_awards where profile_id = :'p4' and badge_key = 'going_places'), 'one follower is not enough');
select test.ok(porch_private.give_automatic_badges() = 0, 'never twice');
select test.ok((select count(*) from public.notices where profile_id = :'p4' and title like 'You got a badge: %') = 3, 'told of each');
rollback;
