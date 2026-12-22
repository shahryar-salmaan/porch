-- 071: your Wallet categories are yours alone.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.wallet_categories (id, profile_id, kind, name, emoji, budget) values (gen_random_uuid(), :'p_bob', 'expense', 'Tea', '☕', 1500);
insert into public.wallet_categories (id, profile_id, kind, name, hidden) values (gen_random_uuid(), :'p_bob', 'expense', 'Rent', true);
select test.ok((select count(*) from public.wallet_categories) = 2, 'add your own and hide a built-in one');
select test.expect_error(format($$insert into public.wallet_categories (id, profile_id, kind, name) values (gen_random_uuid(), %L, 'transfer', 'x')$$, :'p_bob'), 'check constraint');
select test.expect_error($$delete from public.wallet_categories$$, 'permission denied');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from public.wallet_categories) = 0, 'nobody else sees them');
select test.expect_error(format($$insert into public.wallet_categories (id, profile_id, kind, name) values (gen_random_uuid(), %L, 'expense', 'x')$$, :'p_bob'), 'row-level security');
reset role;
rollback;
