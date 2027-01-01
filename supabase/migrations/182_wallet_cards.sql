-- 182: credit cards in the Wallet: how much the card allows, and the day of the month it must be paid.
-- Safe to run again. Older apps don't send these two, so what is set here stays as it is.
begin;

-- null: not a credit card; 0: a credit card whose limit wasn't told
alter table public.wallet_accounts add column if not exists credit_limit numeric(14,2);
alter table public.wallet_accounts add column if not exists due_day smallint;

alter table public.wallet_accounts drop constraint if exists wallet_accounts_credit_limit_ok;
alter table public.wallet_accounts add constraint wallet_accounts_credit_limit_ok check (credit_limit is null or (credit_limit >= 0 and credit_limit < 1e12));
alter table public.wallet_accounts drop constraint if exists wallet_accounts_due_day_ok;
alter table public.wallet_accounts add constraint wallet_accounts_due_day_ok check (due_day is null or due_day between 1 and 31);

notify pgrst, 'reload schema';
commit;
