-- 179: the brain test's and the EQ test's results: each its own audience, only through save_test.
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('tt_a@test', '{"username":"tta","display_name":"A"}'), ('tt_b@test', '{"username":"ttb","display_name":"B"}');
select id as a from auth.users where email = 'tt_a@test' \gset
select id as b from auth.users where email = 'tt_b@test' \gset
select id as pa from public.profiles where username = 'tta' \gset
select test.ok(not has_function_privilege('anon', 'public.save_test(text,text,text,boolean)', 'execute'), 'not without an account');
set role authenticated;
select set_config('request.jwt.claim.sub', :'a', false);
select public.save_personality('INFP-62-75-81-56', 'everyone');
select public.save_test('brain', '4-5-3-4', 'everyone');
select public.save_test('feelings', '72-88-60-100-0', 'friends');
select test.ok((select brain = '4-5-3-4' and brain_for = 'everyone' and feelings = '72-88-60-100-0' and personality like 'INFP%' from public.profile_about(:'pa')), 'A has all three');
select test.ok(public.profile_preview('friend')->'about'->>'feelings' <> '' and public.profile_preview('public')->'about'->>'feelings' = ''
  and public.profile_preview('public')->'about'->>'brain' <> '', 'View as says the same');
select test.expect_error($$select public.save_test('brain', '4-5-3-6')$$, 'brain_check');
select test.expect_error($$select public.save_test('feelings', '72-88-60-90-101')$$, 'feelings_check');
select test.expect_error($$select public.save_test('brain', '4-5-3-4', 'staff')$$, 'tests_for_check');
select test.expect_error($$select public.save_test('gender', 'x')$$, 'bad_choice');
select set_config('request.jwt.claim.sub', :'b', false);
select test.ok((select brain = '4-5-3-4' and brain_for is null and feelings = '' and feelings_for is null from public.profile_about(:'pa')), 'a stranger sees only what is for everyone');
select set_config('request.jwt.claim.sub', :'a', false);
select public.save_test('brain', '');
select test.ok((select brain = '' and feelings <> '' from public.profile_about(:'pa')), 'only that one is taken away');
-- the history (180): each new result with its day, only for oneself
select test.ok((select count(*) from public.test_results) = 3 and (select result from public.test_results where test = 'brain') = '4-5-3-4', 'all three are written down, also the one taken off the profile');
select public.save_test('feelings', '72-88-60-100-0', 'everyone');
select public.save_test('feelings', '72-88-60-100-0', 'only_me', false);
select test.ok((select count(*) from public.test_results where test = 'feelings') = 1, 'another audience is no new result');
select public.save_test('feelings', '80-88-60-100-0', 'only_me', true);
select test.ok((select count(*) from public.test_results where test = 'feelings') = 2, 'a new one is');
select public.save_test('feelings', '80-88-60-100-0', 'only_me', true);
select test.ok((select count(*) from public.test_results where test = 'feelings') = 2, 'sent twice is one');
reset role;
update public.test_results set taken_at = now() - interval '1 year' where test = 'feelings';
set role authenticated;
select public.save_test('feelings', '80-88-60-100-0', 'only_me', true);
select test.ok((select count(*) from public.test_results where test = 'feelings') = 3, 'the same result a year later counts');
select test.expect_error($$insert into public.test_results (profile_id, test, result) values (public.me(), 'brain', '5-5-5-5')$$, 'permission denied');
select test.expect_error($$update public.test_results set taken_at = now()$$, 'permission denied');
select set_config('request.jwt.claim.sub', :'b', false);
select test.ok((select count(*) from public.test_results) = 0, 'nobody else reads them');
delete from public.test_results;
select set_config('request.jwt.claim.sub', :'a', false);
select set_config('porch.view_profile', :'pa', false);
select test.ok((select count(*) from public.test_results) = 0, 'not in "See as them"');
select set_config('porch.view_profile', '', false);
delete from public.test_results where test = 'brain';
select test.ok((select count(*) from public.test_results) = 4, 'you delete your own');
reset role;
select test.ok(coalesce(public.public_page('tta')::text, '') !~ 'brain|feelings', 'never on the public page');
rollback;
