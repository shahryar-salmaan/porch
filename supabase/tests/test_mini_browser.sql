-- 176: the Browser's locked things are yours alone, and two phones never overwrite each other.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
\set a `printf 'a%.0s' $(seq 64)`
\set b `printf 'b%.0s' $(seq 64)`
\set lock `printf 'L%.0s' $(seq 60)`
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.browser_sync_get(0) = '{"on": true}', 'nothing is there before someone starts it');
select public.browser_sync_start(:'lock')->>'key' as k \gset
select test.ok(public.browser_sync_start(:'lock' || 'other')->>'lock' = :'lock', 'the first phone''s key stands');
select public.browser_sync_put(:'k', jsonb_build_array(jsonb_build_object('id', :'a', 'data', 'one', 'rev', 0)))->'saved'->0->>'rev' as r1 \gset
select test.ok(public.browser_sync_put(:'k', jsonb_build_array(jsonb_build_object('id', :'a', 'data', 'two', 'rev', 0)))->'newer'->0->>'data' = 'one', 'a phone that did not know of a change gets it back');
select public.browser_sync_put(:'k', jsonb_build_array(jsonb_build_object('id', :'a', 'data', 'two', 'rev', :r1), jsonb_build_object('id', :'b', 'data', 'new', 'rev', 0)));
select test.ok(jsonb_array_length(public.browser_sync_get(:r1)->'items') = 2 and jsonb_array_length(public.browser_sync_get(999999999)->'items') = 0, 'only what changed is sent');
select test.ok(public.browser_sync_put(gen_random_uuid(), '[]') = '{"gone": true}', 'an old key can write nothing');
select test.expect_error(format($$select public.browser_sync_put(%L, '[{"id":"facebook.com","data":"x"}]')$$, :'k'), 'check constraint');
select test.expect_error($$select * from public.browser_items$$, 'permission denied');
select test.expect_error($$select * from public.browser_keys$$, 'permission denied');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(public.browser_sync_get(0) = '{"on": true}', 'nobody else gets it');
select test.ok(public.browser_sync_put(:'k', jsonb_build_array(jsonb_build_object('id', :'a', 'data', 'x', 'rev', 0))) = '{"gone": true}', 'nobody else writes there');
-- never in the owner's view
select set_config('request.jwt.claim.sub', :'bob', false);
select set_config('porch.view_as', gen_random_uuid()::text, true);
select test.expect_error('select public.browser_sync_get(0)', 'not in this view');
select set_config('porch.view_as', '', true);
reset role;
update porch_private.rules set value = 0 where key = 'browser.sync_mb';
insert into porch_private.rules (key, value) select 'browser.sync_mb', 0 where not exists (select 1 from porch_private.rules where key = 'browser.sync_mb');
set role authenticated;
select test.ok(public.browser_sync_get(0) = '{"on": false}', 'the rule turns it off');
select test.expect_error(format($$select public.browser_sync_put(%L, '[{"id":"%s","data":"x"}]')$$, :'k', repeat('c', 64)), 'browser is full');
reset role;
delete from porch_private.rules where key = 'browser.sync_mb';
set role authenticated;
select public.browser_sync_stop();
select test.ok(public.browser_sync_get(0) = '{"on": true}', 'stopping takes everything away');
reset role;
select test.ok(not exists (select 1 from public.browser_items where profile_id = :'p_bob'), 'and nothing is left');
rollback;
