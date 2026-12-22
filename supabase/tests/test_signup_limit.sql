-- 053: new accounts per network: 3 an hour, 10 a day; IPv6 counts per /64.
begin;
create or replace function pg_temp.signup(ip text, provider text default 'email') returns jsonb language sql as $$
  select public.porch_require_google_signup(jsonb_build_object(
    'metadata', jsonb_build_object('ip_address', ip),
    'user', jsonb_build_object('app_metadata', jsonb_build_object('provider', provider))));
$$;

select test.ok(pg_temp.signup('198.51.100.7') = '{}' and pg_temp.signup('198.51.100.7', 'google') = '{}'
  and pg_temp.signup('::ffff:198.51.100.7') = '{}', 'three people on one shared network can sign up');
select test.ok(pg_temp.signup('198.51.100.7') #>> '{error,http_code}' = '429', 'the fourth in an hour waits');
select test.ok(pg_temp.signup('198.51.100.8') = '{}', 'another network is not affected');

-- An hour later, the network can sign up again, up to 10 a day.
update porch_private.signup_attempts set created_at = created_at - interval '2 hours' where network = '198.51.100.7';
select test.ok(pg_temp.signup('198.51.100.7') = '{}', 'the hourly limit resets');
insert into porch_private.signup_attempts (network, created_at)
  select '198.51.100.7', now() - interval '3 hours' from generate_series(1, 6);
select test.ok(pg_temp.signup('198.51.100.7') #>> '{error,http_code}' = '429', 'at most 10 a day');

-- IPv6: the next address in the same /64 is the same connection.
select test.ok(pg_temp.signup('2001:db8:1:2::1') = '{}' and pg_temp.signup('2001:db8:1:2::2') = '{}'
  and pg_temp.signup('2001:db8:1:2:ffff::9') = '{}', 'IPv6 sign-ups');
select test.ok(pg_temp.signup('2001:db8:1:2::abcd') #>> '{error,http_code}' = '429', 'changing IPv6 address in the same /64 does not help');
select test.ok(pg_temp.signup('2001:db8:1:3::1') = '{}', 'a different IPv6 connection can sign up');

select test.ok(pg_temp.signup('not an ip') #>> '{error,http_code}' = '403', 'unknown network is refused');
select test.ok(pg_temp.signup('198.51.100.9', 'github') #>> '{error,http_code}' = '403', 'unsupported providers are refused');
select test.ok(not has_function_privilege('authenticated', 'public.porch_require_google_signup(jsonb)', 'execute')
  and not has_function_privilege('anon', 'public.porch_require_google_signup(jsonb)', 'execute'), 'apps cannot run the hook');
select test.ok(not has_schema_privilege('authenticated', 'porch_private', 'usage'), 'sign-up networks stay private');
rollback;
