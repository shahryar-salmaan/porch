-- 174: bills, debts, goals and budgets are yours alone, and nothing old changes.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.wallet_accounts (id, profile_id, name, currency) values ('17400000-0000-0000-0000-000000000001', :'p_bob', 'Cash', 'BDT'), ('17400000-0000-0000-0000-000000000002', :'p_bob', 'Dollars', 'USD');
-- as an older app writes it
insert into public.wallet_entries (id, profile_id, account_id, kind, amount) values ('17400000-0000-0000-0000-000000000003', :'p_bob', '17400000-0000-0000-0000-000000000001', 'expense', 50);
insert into public.wallet_plans (id, profile_id, kind, name, amount, repeats, day, next_on) values ('17400000-0000-0000-0000-000000000004', :'p_bob', 'bill', 'Internet', 1000, 'month', 31, '2027-01-31');
select test.ok((select plan_id is null and to_amount is null from public.wallet_entries where id = '17400000-0000-0000-0000-000000000003'), 'entries of older apps work');
insert into public.wallet_entries (id, profile_id, account_id, kind, amount, to_account_id, to_amount, plan_id) values (gen_random_uuid(), :'p_bob', '17400000-0000-0000-0000-000000000001', 'transfer', 1220, '17400000-0000-0000-0000-000000000002', 10, null);
select test.expect_error(format($$insert into public.wallet_entries (id, profile_id, account_id, kind, amount, to_amount) values (gen_random_uuid(), %L, '17400000-0000-0000-0000-000000000001', 'expense', 5, 5)$$, :'p_bob'), 'to_amount');
select test.expect_error(format($$insert into public.wallet_plans (id, profile_id, kind, amount) values (gen_random_uuid(), %L, 'loan', 5)$$, :'p_bob'), 'check constraint');
select test.expect_error($$delete from public.wallet_plans$$, 'permission denied');
-- credit cards (update 182)
update public.wallet_accounts set kind = 'card', credit_limit = 50000, due_day = 15 where id = '17400000-0000-0000-0000-000000000001';
select test.ok((select credit_limit = 50000 and due_day = 15 from public.wallet_accounts where id = '17400000-0000-0000-0000-000000000001'), 'a card has a limit and a day to pay');
select test.expect_error($$update public.wallet_accounts set due_day = 32 where id = '17400000-0000-0000-0000-000000000001'$$, 'wallet_accounts_due_day_ok');
select test.expect_error($$update public.wallet_accounts set credit_limit = -1 where id = '17400000-0000-0000-0000-000000000001'$$, 'wallet_accounts_credit_limit_ok');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from public.wallet_plans) = 0, 'nobody else sees plans');
select test.expect_error(format($$insert into public.wallet_plans (id, profile_id, kind, amount) values (gen_random_uuid(), %L, 'goal', 5)$$, :'p_bob'), 'row-level security');
-- the owner's view: nothing until opening the Wallet was logged
select set_config('request.jwt.claim.sub', :'bob', false);
select set_config('porch.view_as', gen_random_uuid()::text, true);
select test.ok((select count(*) from public.wallet_plans) = 0, 'a view sees plans only after it was logged');
reset role;
rollback;
