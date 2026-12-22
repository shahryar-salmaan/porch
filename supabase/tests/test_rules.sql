-- 066: rules in one place; owner changes them; new accounts get lower limits; sign-ups can be paused.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_alice from public.profiles where username = 'alice' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error($$select * from public.admin_rules()$$, 'not_allowed');
select test.expect_error($$select public.admin_set_rule('posts.per_hour', 5)$$, 'not_allowed');
select test.expect_error($$select public.rule('posts.per_hour')$$, 'permission denied');
select set_config('request.jwt.claim.sub', :'adam', false);
select test.ok((select value = 100 and def = 100 from public.admin_rules() where key = 'posts.per_hour'), 'admins can see the rules');
select test.expect_error($$select public.admin_set_rule('posts.per_hour', 5)$$, 'not_allowed');
select set_config('request.jwt.claim.sub', :'owner', false);
select test.expect_error($$select public.admin_set_rule('posts.per_hour', 100000)$$, 'out_of_range');
select test.expect_error($$select public.admin_set_rule('made.up', 5)$$, 'unknown_rule');
select public.admin_set_rule('posts.per_hour', 2);
select test.ok((select value = 2 from public.admin_rules() where key = 'posts.per_hour'), 'the owner changes a rule');
reset role;
select test.ok(exists (select 1 from public.audit_log where action = 'rule.set' and details->>'rule' = 'posts.per_hour'), 'the change is in the audit log');

-- alice's account is old: the everyone limit applies (set to what she posted this hour, plus 2)
update auth.users set created_at = now() - interval '30 days' where id = :'alice';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select count(*) as n from public.posts where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids()) \gset
reset role;
update porch_private.rules set value = :n + 2 where key = 'posts.per_hour';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.posts (author_id, body) values (:'p_alice', 'one'), (:'p_alice', 'two');
select test.expect_error(format($$insert into public.posts (author_id, body) values (%L, 'three')$$, :'p_alice'), 'rate_limited');
-- a new account gets the new-account limit instead (5 by default)
reset role;
select test.ok(public.rule('new.posts_per_hour') = 20, 'new accounts: 20 posts an hour by default');
update auth.users set created_at = now() - interval '1 hour' where id = :'alice';
update porch_private.rules set value = 500 where key = 'posts.per_hour';
insert into porch_private.rules (key, value) values ('new.posts_per_hour', :n + 3);
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.posts (author_id, body) values (:'p_alice', 'three');
select test.expect_error(format($$insert into public.posts (author_id, body) values (%L, 'four')$$, :'p_alice'), 'rate_limited');
reset role;

-- pausing sign-ups
insert into porch_private.rules (key, value) values ('signup.open', 0) on conflict (key) do update set value = 0;
select test.ok(public.porch_require_google_signup(jsonb_build_object('metadata', jsonb_build_object('ip_address', '203.0.113.50'),
  'user', jsonb_build_object('app_metadata', jsonb_build_object('provider', 'email')))) #>> '{error,message}' like 'New sign-ups are paused%', 'sign-ups can be paused');
rollback;
