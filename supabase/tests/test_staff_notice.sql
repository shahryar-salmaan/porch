-- 148: "Message as Porch" is a power of its own.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.staff_roles;
insert into public.staff_roles (owner_id, role) values (:'alice', 'owner'), (:'bob', 'verifier');
insert into public.profiles (username, display_name, is_page) values ('carolspage', 'Carol''s page', true) returning id as page \gset
insert into public.page_admins (page_id, owner_id, role) values (:'page', :'carol', 'owner') on conflict do nothing;
create temp table was as select profile_id, count(*) n from public.notices group by 1;
grant select on was to authenticated;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.has_perm('notice.send') and not public.has_perm('users.restrict'), 'a badge reviewer writes as Porch and limits nobody');
select test.ok(public.send_notice(:'page', 'Your badge request', 'Please show us it is yours.') is not null, 'to a page');
reset role;
select test.ok((select count(*) from public.notices where profile_id = :'page') = 1, 'the page gets it');
select test.ok(exists (select from public.notices where profile_id = :'p_carol' and body like 'About your page Carol''s page:%show us%'), 'and so does the person behind it');
select test.ok(not exists (select from public.audit_log where action = 'notice.sent' and details::text like '%' || :'p_carol' || '%'), 'whom staff are not told about');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_staff_powers(:'p_bob', array['verification.review', 'badges.manage']);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.send_notice(%L, 'x', 'y')$$, :'p_carol'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_staff_role(:'p_bob', 'support');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.send_notice(%L, 'x', 'y')$$, :'p_carol'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_staff_powers(:'p_bob', array['reports.view', 'notice.send']);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.send_notice(:'p_carol', 'x', 'y') is not null, 'the owner can give it to anyone in the team');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format($$select public.send_notice(%L, 'x', 'y')$$, :'p_bob'), 'not_allowed');
reset role;
rollback;
