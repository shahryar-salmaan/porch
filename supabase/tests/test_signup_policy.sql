begin;
select test.ok(not has_function_privilege('anon','public.owner_signup_policy_request(text)','execute'), 'anonymous access denied');
select id as owner from auth.users where email='owner@test' \gset
select id as admin from auth.users where email='adam@test' \gset
select set_config('request.jwt.claim.sub', :'admin', true);
set local role authenticated;
select test.expect_error($$select public.owner_signup_policy_request('read')$$, 'not_allowed');
select set_config('request.jwt.claim.sub', :'owner', true);
select test.ok(public.owner_signup_policy_request('read'), 'owner sees status');
select test.expect_error($$select public.owner_signup_policy_request('skip')$$,'recent_verification_required');
select set_config('request.jwt.claims',jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now()))))::text,true);
select test.ok(public.owner_signup_policy_request('require'), 'verified owner can request a change');
select test.expect_error($$select public.owner_signup_policy_request('other')$$,'not_allowed');
reset role;
rollback;

begin;
insert into auth.users (email, raw_app_meta_data, email_confirmed_at)
values ('google-registration@example.test', '{"provider":"google"}', now())
returning id as google_account \gset

select test.ok(not exists (select 1 from public.profile_owners where owner_id = :'google_account'),
  'Google account starts with no Porch profile');

select set_config('request.jwt.claim.sub', :'google_account', true);
set local role authenticated;
select test.expect_error($$select public.finish_google_signup('google_test', 'Google Tester', false, '2026-12-29')$$,
  'terms_required');
select test.expect_error($$select public.finish_google_signup('google_test', 'Google Tester', true, 'older')$$,
  'terms_required');
select test.expect_error($$select public.create_profile('google_alt', 'Alternate')$$, 'profile_setup_required');
select test.expect_error($$select public.create_page('google_page', 'Page', '')$$, 'profile_setup_required');
select test.expect_error($$select public.finish_google_signup('alice', 'Google Tester', true, '2026-12-29')$$,
  'username_taken');
select public.finish_google_signup('google_test', 'Google Tester', true, '2026-12-29') as google_profile \gset
select test.ok(public.me() = :'google_profile', 'first profile is active');
select test.ok(public.finish_google_signup('google_retry', 'Retry', true, '2026-12-29') = :'google_profile',
  'retry returns the same main profile');
reset role;

select test.ok((select raw_app_meta_data ->> 'porch_terms_version' from auth.users where id = :'google_account') = '2026-12-29',
  'agreement version is recorded in trusted metadata');
select test.ok((select count(*) from public.profile_owners where owner_id = :'google_account') = 1,
  'exactly one profile is created');
rollback;
