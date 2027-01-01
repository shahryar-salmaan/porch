-- 146: a role for each job, and single powers per person.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.staff_roles;
insert into public.staff_roles (owner_id, role) values (:'alice', 'owner');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.set_staff_role(%L, 'owner')$$, :'p_bob'), 'bad_role');
select test.expect_error(format($$select public.set_staff_role(%L, 'boss')$$, :'p_bob'), 'bad_role');
select test.expect_error(format($$select public.set_staff_powers(%L, array['users.ban'])$$, :'p_bob'), 'not_staff');
select public.set_staff_role(:'p_bob', 'verifier');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.has_perm('verification.review') and not public.has_perm('users.ban') and not public.has_perm('reports.view'), 'a badge reviewer looks at badges only');
select test.ok(not public.is_admin(), 'and is no admin');
select test.expect_error($$select public.bot_requests()$$, 'not_allowed');
select test.expect_error($$select public.send_broadcast('Hi', 'Hello')$$, 'not_allowed');
select test.expect_error(format($$select public.set_staff_powers(%L, array['users.ban'])$$, :'p_bob'), 'not_allowed');
select test.expect_error(format($$select public.set_staff_role(%L, 'support')$$, :'p_carol'), 'not_allowed');
select test.expect_error($$update public.staff_roles set extra = array['users.ban']$$, 'permission denied');
-- one more power, one less
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.set_staff_powers(%L, array['platform.config'])$$, :'p_bob'), 'bad_power');
select test.expect_error(format($$select public.set_staff_powers(%L, array['roles.manage_admins'])$$, :'p_bob'), 'bad_power');
select test.expect_error(format($$select public.set_staff_powers(%L, array['roles.manage'])$$, :'p_bob'), 'bad_power');
select test.expect_error(format($$select public.set_staff_powers(%L, array[null]::text[])$$, :'p_bob'), 'bad_power');
select test.expect_error(format($$select public.set_staff_powers(%L, array['users.ban'])$$, :'p_alice'), 'cannot_change_owner');
select public.set_staff_powers(:'p_bob', array['verification.review', 'bots.review', 'announce.send']);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.has_perm('bots.review') and public.has_perm('verification.review') and not public.has_perm('badges.manage') and not public.has_perm('stats.view') and public.has_perm('roles.view'), 'given and taken');
select test.ok((public.my_staff() ->> 'permissions') like '%bots.review%' and (public.my_staff() ->> 'permissions') not like '%badges.manage%', 'the apps are told the same');
select test.ok(public.bot_requests() is not null, 'bots can be reviewed now');
select test.ok(public.bot_requests()::text not like '%owner_id%', 'without whose they are');
select test.ok((select count(*) from public.admin_broadcasts()) >= 0, 'and announcements seen');
select test.ok((select count(*) from json_array_elements(public.staff_team()) x where (x ->> 'custom')::boolean) = 1, 'the team shows it');
select test.expect_error($$select * from public.linked_profiles(public.me())$$, 'admins only');
-- another role starts fresh; its usual powers can be brought back
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_staff_role(:'p_bob', 'admin');
select public.set_staff_powers(:'p_bob', (select array_agg(x) from unnest(public.role_permissions('admin')) x where x <> 'users.ban'));
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not public.has_perm('users.ban') and not public.has_perm('announce') and public.has_perm('announce.send') and public.has_perm('users.email'), 'an admin without bans');
select test.expect_error(format($$select public.set_staff_role(%L, 'safety')$$, :'p_carol'), 'not_allowed');
select public.set_staff_role(:'p_carol', 'community');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_staff_powers(:'p_bob', null);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.has_perm('users.ban') and not public.has_perm('platform.config'), 'the usual powers again');
select public.set_staff_role(:'p_carol', 'safety');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(public.has_perm('users.ban') and not public.has_perm('users.email') and not public.has_perm('audit.view'), 'a safety lead bans, no more');
select test.expect_error(format($$select public.ban_profile_owner(%L, 'x')$$, :'p_bob'), '');
-- a banned staff member has no powers
reset role;
insert into public.banned_accounts (owner_id, reason) values (:'carol', 'x');
set role authenticated;
select test.ok(not public.has_perm('users.ban') and not public.has_perm('reports.view') and public.my_staff() ->> 'role' is null, 'banned: nothing');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select count(*) from public.audit_log where action = 'staff.powers_changed') = 3, 'all in the audit log');
reset role; set role anon;
select test.expect_error($$select public.staff_team()$$, 'permission denied');
reset role;
rollback;
