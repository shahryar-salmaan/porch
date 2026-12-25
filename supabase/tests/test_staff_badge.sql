-- 136: the Porch Staff badge.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select profile_id as p_adam from public.profile_owners where owner_id = :'adam' and is_main \gset
select id as p_alice from public.profiles where username = 'alice' \gset
update public.profiles set verified = null;
insert into public.profiles (id, username, display_name) values ('aaaaaaaa-1360-4aaa-8aaa-aaaaaaaaaaaa', 'adam_two', 'Second');
insert into public.profile_owners (profile_id, owner_id, is_main) values ('aaaaaaaa-1360-4aaa-8aaa-aaaaaaaaaaaa', :'adam', false);
set role authenticated;
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', :'adam', false);
select test.expect_error(format($$select public.set_verified(%L, 'staff')$$, :'p_adam'), 'owner_only');
select set_config('request.jwt.claim.sub', :'owner', false);
select test.expect_error(format($$select public.set_verified(%L, 'staff')$$, :'p_alice'), 'badge_needs_role');
select public.set_verified(:'p_adam', 'staff');
select public.set_verified(:'p_adam', 'staff');   -- twice is fine
select test.expect_error($$select public.set_verified('aaaaaaaa-1360-4aaa-8aaa-aaaaaaaaaaaa', 'staff')$$, 'badge_on_another');
select test.ok((select count(*) from public.verified_list() where id = :'p_adam') = 0, 'not on the recheck list');
select set_config('request.jwt.claim.sub', :'adam', false);
select test.expect_error(format($$select public.set_verified(%L, null)$$, :'p_adam'), 'owner_only');
select test.expect_error($$select public.request_verification('staff', 'I work at Porch, really', 'https://example.com')$$, 'already_verified|bad_kind|pending');
reset role;
select test.ok((select verified from public.profiles where id = :'p_adam') = 'staff', 'the owner gave it');
-- another role keeps it, leaving the team ends it
set role authenticated;
select set_config('request.jwt.claim.sub', :'owner', false);
select public.set_staff_role(:'p_adam', 'support');
reset role; select test.ok((select verified from public.profiles where id = :'p_adam') = 'staff', 'a new role keeps it'); set role authenticated;
select public.set_staff_role(:'p_adam', null);
reset role;
select test.ok((select verified is null from public.profiles where id = :'p_adam'), 'it goes with the role');
select test.ok((select count(*) from public.verification_checks where profile_id = :'p_adam') = 0, 'and its check too');
-- other badges stay when someone leaves; deleting the whole account works with the badge on
insert into public.staff_roles (owner_id, role) values (:'adam', 'support');
update public.profiles set verified = 'creator' where id = :'p_adam';
delete from public.staff_roles where owner_id = :'adam';
select test.ok((select verified from public.profiles where id = :'p_adam') = 'creator', 'other badges stay');
insert into public.staff_roles (owner_id, role) values (:'adam', 'support');
update public.profiles set verified = 'staff' where id = :'p_adam';
delete from auth.users where id = :'adam';
select test.ok((select count(*) from public.staff_roles where owner_id = :'adam') = 0, 'the account can be deleted');
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', '', false);
rollback;
