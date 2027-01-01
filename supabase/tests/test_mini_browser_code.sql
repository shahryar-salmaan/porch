-- 189: the Browser's six digits: the lock only for who knows them, five tries, then an hour's wait.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
\set salt `printf 'S%.0s' $(seq 24)`
\set inside `printf 'L%.0s' $(seq 80)`
\set proof `printf 'P%.0s' $(seq 44)`
\set other `printf 'Q%.0s' $(seq 44)`
\set bad `printf 'X%.0s' $(seq 44)`
\set lock '2.600000.' :salt '.' :inside
\set lock2 '2.600000.' :salt '.' :inside 'NEW'
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.browser_code_open(:'proof') = '{"gone": true}', 'nothing to open yet');
select test.expect_error(format('select public.browser_code_start(%L, %L)', 'my code is 123456 and nothing else, in plain words', :'proof'), 'not a lock');
select public.browser_code_start(:'lock', :'proof') as s \gset
select test.ok((:'s'::jsonb->>'mine')::boolean, 'the first phone starts it');
select test.ok(not (public.browser_code_start(:'lock2', :'other')->>'mine')::boolean, 'a second one doesn''t take it over');
select test.ok(public.browser_sync_get(0)->>'lock' = '2.600000.' || :'salt' and position(:'inside' in public.browser_sync_get(0)::text || public.browser_sync_start(:'lock2')::text || :'s') = 0, 'the lock itself is never just handed out');
select test.ok(public.browser_code_open(:'bad') = '{"left": 4}', 'a wrong code is counted');
select test.ok(public.browser_code_open(:'proof')->>'lock' = :'lock', 'the right one opens');
select public.browser_code_open(:'bad') from generate_series(1, 4);
select test.ok(public.browser_code_open(null) = '{"wait": 60}', 'after five wrong ones it waits');
select test.ok(public.browser_code_open(:'proof') = '{"wait": 60}', 'then the right one has to wait too');
reset role;
update public.browser_keys set wait_until = now() - interval '1 second' where profile_id = :'p_bob';
set role authenticated;
select test.ok(public.browser_code_open(:'bad') = '{"left": 4}', 'an hour later there are five again');
select test.ok(not public.browser_code_change(gen_random_uuid(), :'lock2', :'other'), 'only for the key that stands');
select test.ok(public.browser_code_change((:'s'::jsonb->>'key')::uuid, :'lock2', :'other'), 'another code');
select test.ok(public.browser_code_open(:'other')->>'lock' = :'lock2' and public.browser_code_open(:'proof') ? 'left', 'the new one opens, the old one doesn''t');
select public.browser_sync_stop();
-- a long password of an older app goes on working, and can become a code
select public.browser_sync_start(repeat('L', 60))->>'key' as k \gset
select test.ok(public.browser_sync_get(0)->>'lock' = repeat('L', 60), 'a long password''s lock is given as before');
select test.ok(public.browser_code_open(:'proof') = '{"gone": true}', 'there is no code for it');
select test.ok(public.browser_code_change(:'k', :'lock', :'proof') and public.browser_code_open(:'proof')->>'lock' = :'lock' and public.browser_sync_get(0)->>'key' = :'k', 'it becomes a code, the key stays');
select set_config('porch.view_as', gen_random_uuid()::text, true);
select test.expect_error(format('select public.browser_code_open(%L)', :'proof'), 'not in this view');
select set_config('porch.view_as', '', true);
select test.expect_error('select * from public.browser_keys', 'permission denied');
set role anon;
select test.expect_error(format('select public.browser_code_open(%L)', :'proof'), 'permission denied');
reset role;
rollback;
