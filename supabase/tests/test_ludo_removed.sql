-- 076: Ludo is gone.
begin;
select test.ok(to_regclass('public.ludo_games') is null, 'the Ludo table is gone');
select test.ok(not exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where n.nspname = 'public' and p.proname like 'ludo\_%'), 'the Ludo functions are gone');
rollback;
