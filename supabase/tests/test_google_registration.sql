-- Run after test_core.sql, which creates the assertion functions.
begin;

select test.ok(public.porch_require_google_signup('{"user":{"app_metadata":{"provider":"google"}}}') #>> '{error,http_code}' = '403',
  'signup without a trusted IP is rejected');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"invalid"},"user":{"app_metadata":{"provider":"google"}}}') #>> '{error,http_code}' = '403',
  'malformed IP is rejected');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"198.51.100.1"},"user":{"app_metadata":{"provider":"google"}}}') = '{}'::jsonb,
  'first Google signup from an address succeeds');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"::ffff:198.51.100.1"},"user":{"app_metadata":{"provider":"google"}}}') #>> '{error,http_code}' = '429',
  'mapped address cannot obtain a second account');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"2001:db8::1"},"user":{"app_metadata":{"provider":"google"}}}') = '{}'::jsonb,
  'a different IPv6 address can sign up');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"2001:0db8:0:0:0:0:0:1"},"user":{"app_metadata":{"provider":"google"}}}') #>> '{error,http_code}' = '429',
  'IPv6 spellings are normalized');
update porch_private.signup_network_windows set expires_at = now() - interval '1 second' where address = '198.51.100.1';
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"198.51.100.1"},"user":{"app_metadata":{"provider":"google"}}}') = '{}'::jsonb,
  'the same address can sign up after expiration');
select test.ok(not has_schema_privilege('authenticated', 'porch_private', 'usage'),
  'registered users cannot access signup IP addresses');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"198.51.100.2"},"user":{"app_metadata":{"provider":"email"}}}') = '{}'::jsonb,
  'regular signup can claim a fresh address');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"198.51.100.2"},"user":{"app_metadata":{"provider":"google"}}}') #>> '{error,http_code}' = '429',
  'Google and password signup share the same IP limit');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"198.51.100.3"},"user":{"app_metadata":{"provider":"email"},"is_anonymous":true}}') #>> '{error,http_code}' = '403',
  'anonymous users cannot claim a signup slot');
select test.ok(public.porch_require_google_signup('{"metadata":{"ip_address":"198.51.100.3"},"user":{"app_metadata":{"provider":"github"},"user_metadata":{"provider":"google"}}}') #>> '{error,http_code}' = '403',
  'unsupported providers cannot spoof provider metadata');
select test.ok(public.porch_require_google_signup('{}') #>> '{error,http_code}' = '403',
  'missing provider is rejected');
select test.ok(not has_function_privilege('authenticated', 'public.porch_require_google_signup(jsonb)', 'execute'),
  'clients cannot run the Auth hook');

insert into auth.users (email, raw_app_meta_data, email_confirmed_at)
values ('google-registration@example.test', '{"provider":"google"}', now())
returning id as google_account \gset

select test.ok(not exists (select 1 from public.profile_owners where owner_id = :'google_account'),
  'Google account starts with no Porch profile');

select set_config('request.jwt.claim.sub', :'google_account', true);
set local role authenticated;
select test.expect_error($$select public.finish_google_signup('google_test', 'Google Tester', false, '2026-12-20')$$,
  'terms_required');
select test.expect_error($$select public.finish_google_signup('google_test', 'Google Tester', true, 'older')$$,
  'terms_required');
select test.expect_error($$select public.create_profile('google_alt', 'Alternate')$$, 'profile_setup_required');
select test.expect_error($$select public.create_page('google_page', 'Page', '')$$, 'profile_setup_required');
select test.expect_error($$select public.finish_google_signup('alice', 'Google Tester', true, '2026-12-20')$$,
  'username_taken');
select public.finish_google_signup('google_test', 'Google Tester', true, '2026-12-20') as google_profile \gset
select test.ok(public.me() = :'google_profile', 'first profile is active');
select test.ok(public.finish_google_signup('google_retry', 'Retry', true, '2026-12-20') = :'google_profile',
  'retry returns the same main profile');
reset role;

select test.ok((select raw_app_meta_data ->> 'porch_terms_version' from auth.users where id = :'google_account') = '2026-12-20',
  'agreement version is recorded in trusted metadata');
select test.ok((select count(*) from public.profile_owners where owner_id = :'google_account') = 1,
  'exactly one profile is created');
rollback;
