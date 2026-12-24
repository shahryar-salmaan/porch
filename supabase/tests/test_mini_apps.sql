-- 063: mini apps are private, sync by updated_at, and stay tidy.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.mini_notes (id, profile_id, title, body) values ('00000000-0000-4000-8000-000000000001', public.me(), 'Shopping', 'eggs');
insert into public.mini_tasks (id, profile_id, title, due_on) values ('00000000-0000-4000-8000-000000000002', public.me(), 'Pay rent', current_date);
insert into public.wallet_accounts (id, profile_id, name, kind, opening) values
  ('00000000-0000-4000-8000-000000000003', public.me(), 'Cash', 'cash', 500),
  ('00000000-0000-4000-8000-000000000004', public.me(), 'bKash', 'mobile', 0);
insert into public.wallet_entries (id, profile_id, account_id, kind, amount, category) values
  ('00000000-0000-4000-8000-000000000005', public.me(), '00000000-0000-4000-8000-000000000003', 'expense', 120, 'Food');
insert into public.wallet_entries (id, profile_id, account_id, kind, amount, to_account_id) values
  ('00000000-0000-4000-8000-000000000006', public.me(), '00000000-0000-4000-8000-000000000003', 'transfer', 100, '00000000-0000-4000-8000-000000000004');
select test.expect_error($$insert into public.wallet_entries (id, profile_id, account_id, kind, amount) values
  ('00000000-0000-4000-8000-000000000007', public.me(), '00000000-0000-4000-8000-000000000003', 'transfer', 5)$$, 'check constraint');
-- an upsert (what the phone sends) updates and moves updated_at forward
select updated_at as t1 from public.mini_notes where id = '00000000-0000-4000-8000-000000000001' \gset
insert into public.mini_notes (id, profile_id, title, body) values ('00000000-0000-4000-8000-000000000001', public.me(), 'Shopping', 'eggs, milk')
  on conflict (id) do update set body = excluded.body;
select test.ok((select updated_at > :'t1'::timestamptz and body = 'eggs, milk' from public.mini_notes where id = '00000000-0000-4000-8000-000000000001'), 'upsert updates and moves the sync time');
select test.expect_error($$delete from public.mini_notes$$, 'permission denied');

-- 117: a note's place by hand
insert into public.mini_notes (id, profile_id, title, position) values ('00000000-0000-4000-8000-000000000117', public.me(), 'Moved', 1766500000.5);
select test.expect_error($$update public.mini_notes set position = 'NaN' where id = '00000000-0000-4000-8000-000000000117'$$, 'check constraint');
update public.mini_notes set deleted = true where id = '00000000-0000-4000-8000-000000000117';

-- 116: repeating tasks with steps, events every working day with a reminder; an older app's upsert leaves them alone
update public.mini_tasks set repeat = 'weekly', steps = '[{"t":"Count it","d":false}]' where id = '00000000-0000-4000-8000-000000000002';
insert into public.mini_tasks (id, profile_id, title) values ('00000000-0000-4000-8000-000000000002', public.me(), 'Pay the rent')
  on conflict (id) do update set title = excluded.title;
select test.ok((select repeat = 'weekly' and jsonb_array_length(steps) = 1 from public.mini_tasks where id = '00000000-0000-4000-8000-000000000002'), 'an older app keeps repeat and steps');
select test.expect_error($$update public.mini_tasks set repeat = 'hourly'$$, 'check constraint');
select test.expect_error($$update public.mini_tasks set steps = '{"t":1}'$$, 'check constraint');
insert into public.mini_events (id, profile_id, title, starts_on, repeat, remind_min) values ('00000000-0000-4000-8000-000000000009', public.me(), 'Class', current_date, 'weekdays', 30);
select test.expect_error($$update public.mini_events set remind_min = 99999$$, 'check constraint');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists (select 1 from public.mini_notes) and not exists (select 1 from public.wallet_entries)
               and not exists (select 1 from public.mini_tasks), 'nobody else can read them');
select test.expect_error(format($$insert into public.mini_notes (id, profile_id, title) values (gen_random_uuid(), %L, 'x')$$, :'p_bob'), 'row-level security');
-- taking over someone's row by reusing its id does not work
select test.expect_error($$insert into public.mini_notes (id, profile_id, title) values ('00000000-0000-4000-8000-000000000001', public.me(), 'mine now')
  on conflict (id) do update set title = excluded.title$$, 'row-level security');
-- nor using someone else's wallet account
insert into public.wallet_accounts (id, profile_id, name) values ('00000000-0000-4000-8000-000000000008', public.me(), 'Mine');
select test.expect_error($$insert into public.wallet_entries (id, profile_id, account_id, kind, amount, to_account_id) values
  (gen_random_uuid(), public.me(), '00000000-0000-4000-8000-000000000008', 'transfer', 5, '00000000-0000-4000-8000-000000000003')$$, 'wallet_account_not_yours');
reset role;
rollback;
