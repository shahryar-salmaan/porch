-- 154: gender in About, at sign-up; badges taken away or approved can be undone; time in Porch is kept.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('ge_a@test', '{"username":"gea","display_name":"A","gender":"female"}'), ('ge_b@test', '{"username":"geb","display_name":"B","gender":"nonsense"}'), ('ge_c@test', '{"username":"gec","display_name":"C"}');
select id as ua from auth.users where email='ge_a@test' \gset
select id as ub from auth.users where email='ge_b@test' \gset
select id as uc from auth.users where email='ge_c@test' \gset
select id as pa from public.profiles where username='gea' \gset
select id as pb from public.profiles where username='geb' \gset
insert into public.friendships (requester, addressee, status) values (:'pa', :'pb', 'accepted');
select test.ok((select gender = 'female' and visibility = 'friends' from public.profile_details where profile_id = :'pa'), 'chosen at sign-up: in About, for friends');
select test.ok(not exists (select 1 from public.profile_details where profile_id = :'pb'), 'nonsense at sign-up is left out');
create function test.shown_gender(p uuid) returns text language sql as $$ select gender from public.profile_about(p) $$;

set local role authenticated;
set local request.jwt.claim.sub = :'ub';
select test.ok(test.shown_gender(:'pa') = 'female', 'B (friend) sees it');
set local request.jwt.claim.sub = :'uc';
select test.ok(coalesce(test.shown_gender(:'pa'), '') = '', 'C (stranger) does not');
set local request.jwt.claim.sub = :'ua';
update public.profile_details set field_visibility = '{"gender":"only_me"}' where profile_id = :'pa';
select test.ok(test.shown_gender(:'pa') = 'female', 'A sees their own');
select test.ok((public.profile_preview('friend') -> 'about') ->> 'gender' = '', 'View as says the same');
set local request.jwt.claim.sub = :'ub';
select test.ok(test.shown_gender(:'pa') = '', 'B no longer: only me');
set local request.jwt.claim.sub = :'ua';
update public.profile_details set field_visibility = '{"gender":"everyone"}', gender = 'private' where profile_id = :'pa';
select test.ok(test.shown_gender(:'pa') = 'private' and (public.profile_preview('public') -> 'about') ->> 'gender' = '', 'A: "prefer not to say", nobody else is told');
set local request.jwt.claim.sub = :'uc';
select test.ok(test.shown_gender(:'pa') = '', 'C sees nothing then');
-- an answer from before stays out of the profile
select public.set_my_gender('male');
select test.ok(not exists (select 1 from public.profile_details where profile_id = public.me()), 'an earlier answer is not on the profile');
select public.tell_gender('male');
select test.ok(test.shown_gender(public.me()) = 'male', 'Home''s question goes in About');
select test.expect_error($$select public.tell_gender('x')$$, 'bad_choice');
reset role;

-- undo
delete from public.staff_roles where role = 'owner';
insert into public.staff_roles (owner_id, role) values (:'uc', 'owner');
update public.profiles set verified = 'creator' where id = :'pa';
update public.profiles set verified = 'person' where id = :'pb';
set local role authenticated;
select public.recheck_verified(:'pa', false, 'test');
select public.recheck_verified(:'pb', false, 'test');
select id as l1 from public.audit_log where action = 'verification.removed' and target_profile = :'pa' \gset
select id as l2 from public.audit_log where action = 'verification.removed' and target_profile = :'pb' \gset
select public.owner_undo(:l1);
select public.owner_undo(:l2);
select test.ok((select verified = 'creator' from public.profiles where id = :'pa') and (select verified = 'person' from public.profiles where id = :'pb'), 'both badges are back');
select test.expect_error(format('select public.owner_undo(%s)', :l1), 'undo_done');
select public.recheck_verified(:'pa', false, 'again');
select max(id) as l3 from public.audit_log where action = 'verification.removed' and target_profile = :'pa' \gset
select public.set_verified(:'pa', 'business');
select test.expect_error(format('select public.owner_undo(%s)', :l3), 'undo_changed');
reset role;
insert into public.audit_log (actor_id, actor_role, action, target_profile, details, result) values (:'uc', 'owner', 'verification.approved', :'pa', '{"kind":"business"}', 'ok') returning id as l4 \gset
set local role authenticated;
select public.owner_undo(:l4);
select test.ok((select verified is null from public.profiles where id = :'pa'), 'an approved badge is taken back');
reset role;

-- time is kept
insert into public.app_time (profile_id, day, seconds) values (:'pa', current_date - 400, 999999);
select porch_private.tidy_daily();
select test.ok(exists (select 1 from public.app_time where profile_id = :'pa' and day = current_date - 400), 'time from more than a year ago is still there');
set local role authenticated;
select test.ok(public.owner_most_active(36500)::text like '%gea%' and public.owner_most_active(30)::text not like '%"gea"%', 'Top people can count all of it');
reset role;
select test.ok(not has_function_privilege('anon', 'public.profile_about(uuid)', 'execute') and has_function_privilege('authenticated', 'public.profile_about(uuid)', 'execute'), 'who may ask');
rollback;
