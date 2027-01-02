-- 136 and 211: Porch's logo beside the staff's names, and the ID badge by hand.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select profile_id as p_adam from public.profile_owners where owner_id = :'adam' and is_main \gset
select id as p_alice from public.profiles where username = 'alice' \gset
update public.profiles set verified = null;
insert into public.profiles (id, username, display_name) values ('aaaaaaaa-1360-4aaa-8aaa-aaaaaaaaaaaa', 'adam_two', 'Second');
insert into public.profile_owners (profile_id, owner_id, is_main) values ('aaaaaaaa-1360-4aaa-8aaa-aaaaaaaaaaaa', :'adam', false);
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', :'owner', false);   -- only the owner can take this name
insert into public.profiles (id, username, display_name, avatar_url, is_page, verified) values ('aaaaaaaa-2110-4aaa-8aaa-aaaaaaaaaaaa', 'porch', 'Porch', 'https://a.supabase.co/storage/v1/object/public/photos/porch.png', true, 'business') on conflict do nothing;
update public.profiles set is_page = true, verified = 'business', avatar_url = 'https://a.supabase.co/storage/v1/object/public/photos/porch.png' where username = 'porch';
select id as porch from public.profiles where username = 'porch' \gset
insert into public.page_admins (page_id, owner_id, role) values (:'porch', :'owner', 'owner'), (:'porch', :'adam', 'admin') on conflict do nothing;
set role authenticated;
-- the staff tick is given no more (211): Porch's page has a team, and its logo stands beside their own tick
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', :'owner', false);
select test.expect_error(format($$select public.set_verified(%L, 'staff')$$, :'p_adam'), 'bad_kind');
select public.set_verified(:'p_adam', 'person');
select public.set_active_profile(:'porch');
select test.expect_error(format($$select public.team_invite(array[%L]::uuid[])$$, :'p_alice'), 'badge_needs_role');
select test.ok(public.team_invite(array[:'p_adam']::uuid[]) = 1, 'the owner asks a staff member');
select test.expect_error($$select public.team_invite(array['aaaaaaaa-1360-4aaa-8aaa-aaaaaaaaaaaa']::uuid[])$$, 'badge_on_another');
select set_config('request.jwt.claim.sub', :'adam', false);
select public.set_active_profile(:'porch');
select test.expect_error(format($$select public.team_invite(array[%L]::uuid[])$$, :'p_adam'), 'owner_only');
select test.expect_error(format($$select public.team_remove(%L)$$, :'p_adam'), 'owner_only');
select public.set_active_profile(:'p_adam');
select public.team_answer(:'porch', true);
select test.ok((select company->>'username' from public.profile_looks where profile_id = :'p_adam') = 'porch', 'the logo shows');
-- another role keeps it, leaving the team ends it, the tick of their own stays
select set_config('request.jwt.claim.sub', :'owner', false);
select public.set_staff_role(:'p_adam', 'support');
reset role; select test.ok((select company is not null from public.profile_looks where profile_id = :'p_adam'), 'a new role keeps it'); set role authenticated;
select public.set_staff_role(:'p_adam', null);
reset role;
select test.ok((select company is null from public.profile_looks where profile_id = :'p_adam'), 'it goes with the role');
select test.ok((select verified from public.profiles where id = :'p_adam') = 'person', 'their own tick stays');
-- the ID badge by hand: the owner only, people only, and not while an ID they sent is waiting
set role authenticated;
select public.set_verified(:'p_alice', 'identity');
reset role;
select test.ok((select verified from public.profiles where id = :'p_alice') = 'identity', 'the owner gives the ID badge by hand');
select test.ok((select count(*) from public.audit_log where action = 'verification.set' and target_profile = :'p_alice' and details->>'to' = 'identity') >= 1, 'and it is logged');
update public.profiles set verified = null where id = :'p_alice';
delete from public.verification_requests where profile_id = :'p_alice';
insert into public.verification_requests (profile_id, kind, note) values (:'p_alice', 'identity', '');
set role authenticated;
select test.expect_error(format($$select public.set_verified(%L, 'identity')$$, :'p_alice'), 'badge_id_waiting');
reset role;
delete from public.verification_requests where profile_id = :'p_alice';
update public.profiles set is_page = true where id = :'p_alice';
set role authenticated;
select test.expect_error(format($$select public.set_verified(%L, 'identity')$$, :'p_alice'), 'badge_people_only');
reset role;
-- other badges stay when someone leaves; deleting the whole account works with the badge on
insert into public.staff_roles (owner_id, role) values (:'adam', 'support');
update public.profiles set verified = 'creator' where id = :'p_adam';
delete from public.staff_roles where owner_id = :'adam';
select test.ok((select verified from public.profiles where id = :'p_adam') = 'creator', 'other badges stay');
insert into public.staff_roles (owner_id, role) values (:'adam', 'support');
delete from auth.users where id = :'adam';
select test.ok((select count(*) from public.staff_roles where owner_id = :'adam') = 0, 'the account can be deleted');
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', '', false);
rollback;
