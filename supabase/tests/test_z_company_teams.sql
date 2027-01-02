-- 211: a company's logo beside the names of its team, and the plain blue tick.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select id as alice from public.profiles where username = 'alice' \gset
select owner_id as alice_a from public.profile_owners where profile_id = :'alice' \gset
select id as bob from public.profiles where username = 'bob' \gset
select owner_id as bob_a from public.profile_owners where profile_id = :'bob' \gset
update public.profiles set verified = null where id in (:'alice', :'bob');
delete from public.blocks where blocker in (:'alice', :'bob') or blocked in (:'alice', :'bob');
delete from public.verification_requests where profile_id in (:'alice', :'bob');
insert into public.profiles (id, username, display_name, avatar_url, is_page) values
  ('aaaaaaaa-2111-4aaa-8aaa-aaaaaaaaaaaa', 'tea_works', 'Tea Works', 'https://a.supabase.co/storage/v1/object/public/photos/tea.png', true), ('aaaaaaaa-2112-4aaa-8aaa-aaaaaaaaaaaa', 'boat_co', 'Boat Co', null, true);
insert into public.page_admins (page_id, owner_id, role) values ('aaaaaaaa-2111-4aaa-8aaa-aaaaaaaaaaaa', :'alice_a', 'owner'), ('aaaaaaaa-2112-4aaa-8aaa-aaaaaaaaaaaa', :'alice_a', 'owner');
\set tea aaaaaaaa-2111-4aaa-8aaa-aaaaaaaaaaaa
\set boat aaaaaaaa-2112-4aaa-8aaa-aaaaaaaaaaaa
set role authenticated;
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', :'alice_a', false);
select test.expect_error(format($$select public.team_invite(array[%L]::uuid[])$$, :'bob'), 'team_needs_tick');   -- a person has no team
select public.set_active_profile(:'tea');
select test.expect_error(format($$select public.team_invite(array[%L]::uuid[])$$, :'bob'), 'team_needs_tick');   -- a page without a tick neither
reset role; update public.profiles set verified = 'business' where id in (:'tea', :'boat'); set role authenticated;
select test.ok(public.team_invite(array[:'bob', :'boat']::uuid[]) = 1, 'people only, never pages');
select test.ok(public.team_invite(array[:'bob']::uuid[]) = 0, 'not asked twice');
select test.ok((select not joined from public.page_team() where id = :'bob'), 'waiting');
select test.expect_error('select * from porch_private.page_team', 'permission denied');
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'bob' and actor_id = :'tea' and kind = 'team_invite') = 1, 'told once');
select test.ok(not exists (select 1 from public.profile_looks where profile_id = :'bob' and company is not null), 'nothing shows before a yes');
set role authenticated;
-- somebody else can't say yes for bob
select public.set_active_profile(:'alice');
select test.expect_error(format($$select public.team_answer(%L, true)$$, :'tea'), 'team_gone');
-- bob says no: the page goes on reading "waiting", and asking again tells nobody
select set_config('request.jwt.claim.sub', :'bob_a', false);
select public.set_active_profile(:'bob');
select test.ok(public.team_with(:'tea') = 'invited', 'bob sees the invitation');
select public.team_answer(:'tea', false);
select test.ok(public.team_with(:'tea') is null, 'and it is gone');
select set_config('request.jwt.claim.sub', :'alice_a', false);
select public.set_active_profile(:'tea');
select test.ok((select not joined from public.page_team() where id = :'bob'), 'the page is never told no');
select public.team_remove(:'bob');
select test.ok((select count(*) from public.page_team()) = 0, 'taken off the list');
select public.team_invite(array[:'bob']::uuid[]);
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'bob' and kind = 'team_invite') = 0, 'nobody is asked again within 30 days');
update porch_private.page_team set declined_at = now() - interval '31 days' where person_id = :'bob';
set role authenticated;
select public.team_invite(array[:'bob']::uuid[]);
select public.set_active_profile(:'boat');
select public.team_invite(array[:'bob']::uuid[]);
select set_config('request.jwt.claim.sub', :'bob_a', false);
select public.team_answer(:'tea', true);
select test.ok((select company = jsonb_build_object('id', :'tea', 'username', 'tea_works', 'name', 'Tea Works', 'logo', 'https://a.supabase.co/storage/v1/object/public/photos/tea.png') from public.profile_looks where profile_id = :'bob'), 'the logo of the page');
-- one logo only: another company takes its place
select public.team_answer(:'boat', true);
select test.ok((select company->>'name' from public.profile_looks where profile_id = :'bob') = 'Boat Co' and public.team_with(:'tea') is null, 'one logo');
reset role;
-- what people wear stays, a new picture shows at once, and the company is looked at again
update public.profile_looks set wears = '{"frame":"x"}' where profile_id = :'bob';
set role authenticated;
select set_config('request.jwt.claim.sub', :'owner', false);
select public.set_verified(:'boat', 'organization');
select test.ok((select checked_at is not null from public.verified_list() where id = :'boat'), 'checked');
reset role;
update public.profiles set avatar_url = 'https://a.supabase.co/storage/v1/object/public/photos/famous.png' where id = :'boat';
select test.ok((select company->>'logo' like '%famous.png' and wears->>'frame' = 'x' from public.profile_looks where profile_id = :'bob'), 'the new picture');
set role authenticated;
select test.ok((select checked_at is null from public.verified_list() where id = :'boat'), 'a new picture has to be checked');
-- without its tick the company has no team; with it again the logos are back
select public.set_verified(:'boat', null);
select test.ok((select company is null from public.profile_looks where profile_id = :'bob'), 'no tick, no logo');
select public.set_verified(:'boat', 'business');
select test.ok((select company is not null from public.profile_looks where profile_id = :'bob'), 'and back');
-- leaving, and being asked again at once
select set_config('request.jwt.claim.sub', :'bob_a', false);
select public.team_answer(:'boat', false);
select test.ok((select company is null from public.profile_looks where profile_id = :'bob'), 'left');
select set_config('request.jwt.claim.sub', :'alice_a', false);
select public.set_active_profile(:'boat');
select public.team_invite(array[:'bob']::uuid[]);
select set_config('request.jwt.claim.sub', :'bob_a', false);
select test.ok(public.team_with(:'boat') = 'invited', 'asked again');
select public.team_answer(:'boat', true);
-- the plain blue tick: people only, with a link
select test.ok(public.request_verification('person', 'I am a teacher at a school', 'https://example.com/me') is not null, 'bob asks for the plain blue tick');
select set_config('request.jwt.claim.sub', :'owner', false);
select public.review_verification((select id from public.verification_requests where profile_id = :'bob' and status = 'pending'), true);
reset role;
select test.ok((select verified from public.profiles where id = :'bob') = 'person', 'and gets it');
set role authenticated;
select test.expect_error(format($$select public.set_verified(%L, 'person')$$, :'tea'), 'badge_people_only');
reset role;
-- deleting the company takes its logo from people
delete from public.profiles where id = :'boat';
select test.ok((select company is null and wears->>'frame' = 'x' from public.profile_looks where profile_id = :'bob'), 'a deleted company');
delete from public.profiles where id = :'bob';
select test.ok(not exists (select 1 from porch_private.page_team where person_id = :'bob'), 'a deleted person');
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', '', false);
rollback;
