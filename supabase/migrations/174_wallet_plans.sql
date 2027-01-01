-- 174: a fuller Wallet: bills and regular income, money lent and borrowed, saving goals, a budget for the whole month,
-- and moving money between accounts of different currencies.
-- Only adds: no account, entry or category that is already there is changed. Older apps go on working (they don't see
-- plans, and leave the two new columns of an entry as they are). Safe to run more than once.
begin;

create table if not exists public.wallet_plans (
  id         uuid primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  -- bill: money that goes out (or, with flow 'income', comes in) on set days; lent / borrowed: with a person;
  -- goal: saving for something; budget: the whole month, one per currency
  kind       text not null check (kind in ('bill', 'lent', 'borrowed', 'goal', 'budget')),
  name       text not null default '' check (char_length(name) <= 60),
  emoji      text not null default '' check (char_length(emoji) <= 16),
  amount     numeric(14,2) not null check (amount > 0 and amount < 1e12),
  currency   text not null default 'BDT' check (currency ~ '^[A-Z]{3}$'),
  flow       text not null default 'expense' check (flow in ('expense', 'income')),
  account_id uuid,                       -- where a bill is paid from, or where a goal's money is kept
  category   text not null default '' check (char_length(category) <= 40),
  repeats    text not null default 'none' check (repeats in ('none', 'week', 'month', 'quarter', 'year')),
  day        smallint check (day between 1 and 31),   -- "the 31st" stays the 31st after February
  next_on    date,                       -- when a bill is due, a debt is promised back, or a goal should be reached
  auto       boolean not null default false,          -- the app writes the entry down by itself on the day
  remind     boolean not null default true,
  saved      numeric(14,2) not null default 0 check (saved >= 0 and saved < 1e12),  -- put aside, or paid back outside the accounts
  note       text not null default '' check (char_length(note) <= 300),
  done       boolean not null default false,
  position   int not null default 0,
  deleted    boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

do $$
declare t text := 'wallet_plans';
begin
  execute format('create index if not exists %I on public.%I (profile_id, updated_at)', t || '_sync_idx', t);
  execute format('alter table public.%I enable row level security', t);
  execute format('drop trigger if exists %I on public.%I', t || '_touch', t);
  execute format('create trigger %I before insert or update on public.%I for each row execute function public.mini_touch()', t || '_touch', t);
  execute format('drop trigger if exists %I on public.%I', t || '_limit', t);
  execute format('create trigger %I before insert on public.%I for each row execute function public.mini_limit(%s)', t || '_limit', t, 1000);
  execute format('drop policy if exists "own rows only" on public.%I', t);
  execute format($p$create policy "own rows only" on public.%I for all to authenticated
                    using (public.owns(profile_id)) with check (public.owns(profile_id) and not public.is_banned())$p$, t);
  -- the owner's read-only view: only after opening the Wallet was logged (103)
  execute format('drop policy if exists "a view reads only apps it logged" on public.%I', t);
  execute format('create policy "a view reads only apps it logged" on public.%I as restrictive for select to authenticated
    using ((select coalesce(current_setting(''porch.view_as'', true), '''') = '''')
           or (not deleted and created_at >= (select public.view_as_mini_from(%L))))', t, 'wallet');
  execute format('revoke all on public.%I from anon, authenticated', t);
  execute format('grant select, insert, update on public.%I to authenticated', t);
end $$;

-- An entry that belongs to a bill or a debt says which one. No link the database keeps, because a phone without internet
-- may send the entry before the plan.
alter table public.wallet_entries add column if not exists plan_id uuid;
-- What arrives when money moves to an account of another currency (empty: the same amount).
alter table public.wallet_entries add column if not exists to_amount numeric(14,2);
do $$ begin
  if not exists (select 1 from pg_constraint where conname = 'wallet_entries_to_amount_check' and conrelid = 'public.wallet_entries'::regclass) then
    alter table public.wallet_entries add constraint wallet_entries_to_amount_check check (to_amount is null or (kind = 'transfer' and to_amount > 0 and to_amount < 1e12));
  end if;
end $$;

create or replace function public.mini_cleanup()
returns void language plpgsql security definer set search_path = public as $$
declare t text;
begin
  foreach t in array array['wallet_entries', 'mini_notes', 'mini_tasks', 'mini_events', 'wallet_accounts', 'wallet_categories',
                           'wallet_plans', 'mini_streak_logs', 'mini_streaks'] loop
    execute format('delete from public.%I where profile_id = public.me() and deleted and updated_at < now() - interval ''60 days''', t);
  end loop;
end;
$$;
revoke execute on function public.mini_cleanup() from public, anon;
grant execute on function public.mini_cleanup() to authenticated;

notify pgrst, 'reload schema';
commit;
