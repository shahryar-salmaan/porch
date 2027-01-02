-- 206: a bot uses its maker's own Notes, Tasks, Calendar and Wallet, each only when switched on. Accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as other from auth.users where email = 'alice@test' \gset
select set_config('request.jwt.claim.sub', :'who', true) is not null;
create function pg_temp.room(p_day int) returns void language sql security definer as $$ delete from porch_private.bot_counts; update porch_private.bot_days set n = p_day where what = 'apps saved' $$;
set local role authenticated;
select public.me() as me \gset
select public.create_bot('planbot', 'Planner') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select (now() at time zone 'Asia/Dhaka')::date as today \gset
insert into public.mini_tasks (id, profile_id, title, due_on, repeat) values ('00000000-0000-4000-8000-0000000000a1', :'me', 'Pay rent', :'today', 'monthly'), ('00000000-0000-4000-8000-0000000000a2', :'me', 'Old one', null, 'none');
update public.mini_tasks set deleted = true where id = '00000000-0000-4000-8000-0000000000a2';
insert into public.mini_events (id, profile_id, title, starts_on, repeat) values ('00000000-0000-4000-8000-0000000000b1', :'me', 'Class', :'today'::date - 7, 'weekly');
insert into public.mini_notes (id, profile_id, title, body) values ('00000000-0000-4000-8000-0000000000c1', :'me', 'Ideas', 'one'), ('00000000-0000-4000-8000-0000000000c2', :'me', '', 'plain 100% words');
insert into public.mini_notes (id, profile_id, title, checklist) values ('00000000-0000-4000-8000-0000000000c3', :'me', 'Shopping', '[{"t":"Milk","d":true}]');
insert into public.wallet_accounts (id, profile_id, name, kind, opening) values ('00000000-0000-4000-8000-0000000000d1', :'me', 'Cash', 'cash', 100), ('00000000-0000-4000-8000-0000000000d2', :'me', 'Bank', 'bank', 0);
insert into public.wallet_entries (id, profile_id, account_id, kind, amount, to_account_id, category, happened_on) values
  (gen_random_uuid(), :'me', '00000000-0000-4000-8000-0000000000d1', 'expense', 30, null, 'Food', :'today'), (gen_random_uuid(), :'me', '00000000-0000-4000-8000-0000000000d1', 'transfer', 20, '00000000-0000-4000-8000-0000000000d2', '', :'today');

-- nothing until it is switched on, each by itself
select test.ok(public.bot_my_apps(:'k') = '{"on": []}', 'off at first');
select test.expect_error(format('select public.bot_my_apps(%L, %L)', :'k', a), 'not switched on') from unnest(array['notes', 'tasks', 'calendar', 'wallet', 'streaks']) a;
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'tasks', 'add', '{"title":"x"}'), 'not switched on');
select test.expect_error(format('select public.set_bot_app(%L, %L, true)', :'bot', 'streaks'), 'unknown app');
select public.set_bot_app(:'bot', 'tasks', true);
select test.ok(public.my_bot_apps(:'bot') = '{tasks}' and public.bot_my_apps(:'k') = '{"on": ["tasks"]}', 'only Tasks');
select test.expect_error(format('select public.bot_my_apps(%L, %L)', :'k', 'wallet'), 'not switched on');
select public.set_bot_app(:'bot', a, true) from unnest(array['notes', 'calendar', 'wallet']) a;

-- tasks
select public.bot_my_apps(:'k', 'tasks') as t \gset
select test.ok(jsonb_array_length(:'t'::jsonb -> 'tasks') = 1 and :'t'::jsonb #>> '{tasks,0,title}' = 'Pay rent', 'open tasks, none that is deleted');
select public.bot_my_apps_save(:'k', 'tasks', 'add', '{"title":" Buy eggs ","due_time":"18:00","steps":["a","b"]}') ->> 'id' as new \gset
select test.ok((select title = 'Buy eggs' and due_on = :'today' and steps = '[{"d":false,"t":"a"},{"d":false,"t":"b"}]' from public.mini_tasks where id = :'new'), 'added');
select public.bot_my_apps_save(:'k', 'tasks', 'change', jsonb_build_object('id', :'new', 'due_on', '2030-01-31'));
select test.ok((select title = 'Buy eggs' and due_on = '2030-01-31' and due_time = '18:00' from public.mini_tasks where id = :'new'), 'only what was given changes');
select public.bot_my_apps_save(:'k', 'tasks', 'done', '{"id":"00000000-0000-4000-8000-0000000000a1"}') as d \gset
select test.ok((:'d'::jsonb ->> 'next_on')::date > :'today' and (select done and repeat = 'none' from public.mini_tasks where id = '00000000-0000-4000-8000-0000000000a1')
  and (select count(*) = 1 from public.mini_tasks where title = 'Pay rent' and not done and repeat = 'monthly'), 'ticked, and the next one stands there');
select public.bot_my_apps_save(:'k', 'tasks', 'done', '{"id":"00000000-0000-4000-8000-0000000000a1"}');
select test.ok((select count(*) = 2 from public.mini_tasks where title = 'Pay rent'), 'ticking twice makes no second one');
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'tasks', 'add', '{"title":" "}'), 'check');
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'tasks', x, '{"id":"00000000-0000-4000-8000-0000000000a1"}'), 'bots cannot do that') from unnest(array['delete', 'remove']) x;

-- calendar
select public.bot_my_apps(:'k', 'calendar', :'today', :'today'::date + 14) as c \gset
select test.ok(jsonb_array_length(:'c'::jsonb -> 'events') = 3 and :'c'::jsonb #>> '{events,0,day}' = :'today', 'every week it falls on');
select test.expect_error(format('select public.bot_my_apps(%L, %L, %L, %L)', :'k', 'calendar', '2027-01-01', '2028-01-01'), 'at most 62 days');
select public.bot_my_apps_save(:'k', 'calendar', 'add', '{"title":"Trip","starts_on":"2030-03-01","ends_on":"2030-03-03"}') ->> 'id' as ev \gset
select public.bot_my_apps_save(:'k', 'calendar', 'change', jsonb_build_object('id', :'ev', 'starts_on', '2030-03-10'));
select test.ok((select ends_on = '2030-03-12' from public.mini_events where id = :'ev'), 'moved with its length');

-- notes: how they begin, or what is looked for; only added to
select test.ok(jsonb_array_length(public.bot_my_apps(:'k', 'notes') -> 'notes') = 3, 'the notes');
select test.ok(jsonb_array_length(public.bot_my_apps(:'k', 'notes', null, null, '100%') -> 'notes') = 1 and public.bot_my_apps(:'k', 'notes', null, null, 'milk') #>> '{notes,0,list,0,t}' = 'Milk', 'found by words');
select public.bot_my_apps_save(:'k', 'notes', 'more', '{"id":"00000000-0000-4000-8000-0000000000c1","text":"two"}');
select public.bot_my_apps_save(:'k', 'notes', 'more', '{"id":"00000000-0000-4000-8000-0000000000c3","list":["Eggs"]}');
select test.ok((select body = 'one' || chr(10) || 'two' from public.mini_notes where title = 'Ideas') and (select checklist = '[{"t":"Milk","d":true},{"t":"Eggs","d":false}]' from public.mini_notes where title = 'Shopping'), 'added at the end, what was there stays');
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'notes', 'change', '{"id":"00000000-0000-4000-8000-0000000000c1","text":""}'), 'bots cannot do that');
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'notes', 'add', '{}'), 'nothing to write');

-- wallet
select public.bot_my_apps(:'k', 'wallet') as w \gset
select test.ok((select string_agg(x ->> 'name' || (x ->> 'has_now')::numeric::int, ',' order by x ->> 'name') from jsonb_array_elements(:'w'::jsonb -> 'accounts') x) = 'Bank20,Cash50', 'what is in each account');
select test.ok(:'w'::jsonb #>> '{totals,0,category}' = 'Food' and jsonb_array_length(:'w'::jsonb -> 'totals') = 1, 'moving money is not spending');
select public.bot_my_apps_save(:'k', 'wallet', 'add', '{"kind":"expense","amount":12.5,"account":"cash","category":"Snacks & tea"}');
select test.ok((select count(*) = 1 from public.wallet_entries where amount = 12.5 and category = 'Snacks & tea' and happened_on = :'today'), 'written down');
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'wallet', 'add', j), e) from (values ('{"kind":"transfer","amount":1,"account":"cash"}', 'expense or income'), ('{"kind":"expense","amount":-1,"account":"cash"}', 'check'), ('{"kind":"expense","amount":1,"account":"nope"}', 'no such account')) x(j, e);

-- a few a day
reset role; select pg_temp.room(200); set local role authenticated;
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'tasks', 'add', '{"title":"x"}'), 'enough for today');
-- somebody else can't see or switch anything, and can't reach these rows through a bot of their own
select set_config('request.jwt.claim.sub', :'other', true) is not null;
select test.ok(public.my_bot_apps(:'bot') = '{}', 'not theirs to see');
select test.expect_error(format('select public.set_bot_app(%L, %L, %s)', :'bot', 'wallet', o), 'not_allowed') from unnest(array['true', 'false']) o;
select public.create_bot('otherplanbot', 'Other') as made2 \gset
select public.set_bot_app((:'made2'::jsonb ->> 'profile_id')::uuid, 'notes', true);
select test.ok(public.bot_my_apps(:'made2'::jsonb ->> 'key', 'notes')::text not like '%Ideas%', 'only your own things');
-- switched off: nothing from now on
select set_config('request.jwt.claim.sub', :'who', true) is not null;
select public.set_bot_app(:'bot', 'notes', false);
select test.expect_error(format('select public.bot_my_apps(%L, %L)', :'k', 'notes'), 'not switched on');
reset role;
select test.ok(porch_private.next_due('2027-01-31', 'monthly', '2027-02-10') = '2027-02-28' and porch_private.next_due('2027-01-28', 'weekdays', '2027-01-28') = '2027-01-31' and porch_private.next_due('2027-01-01', 'weekly', '2027-01-08') = '2027-01-15'
  and porch_private.next_due('2024-02-29', 'yearly', '2027-01-01') = '2027-02-28', 'the next days are the same as in the apps');
rollback;
