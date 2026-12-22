-- 063: mini apps, the start of Porch as a "digital home": Notes, Tasks, Calendar events and
-- Wallet (money tracker). Everything here is private to its owner: no policy lets anyone
-- else read it, staff included. Safe to run more than once.
--
-- How the apps sync (so they work offline): the phone makes each row's id itself, keeps a
-- copy of everything, and sends changes when it can. updated_at is set by the database on
-- every change, so the phone asks only for rows changed since its last sync. Deleting sets
-- deleted = true (so other phones learn about it); such rows are removed for good after 60 days.

-- Shared pieces ---------------------------------------------------------------------------

create or replace function public.mini_touch()
returns trigger language plpgsql set search_path = public as $$
begin
  new.updated_at := clock_timestamp();
  if tg_op = 'UPDATE' then
    new.profile_id := old.profile_id;      -- a row never moves to someone else
    new.created_at := old.created_at;
  end if;
  return new;
end;
$$;
revoke execute on function public.mini_touch() from public, anon, authenticated;

-- At most p_max rows per person in each app, so nobody can fill the database.
create or replace function public.mini_limit()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_max int := tg_argv[0]::int; v_count int;
begin
  execute format('select count(*) from %I.%I where profile_id = $1', tg_table_schema, tg_table_name)
    into v_count using new.profile_id;
  if v_count >= v_max then
    raise exception 'mini_app_full' using errcode = 'P0001', hint = format('At most %s items.', v_max);
  end if;
  return new;
end;
$$;
revoke execute on function public.mini_limit() from public, anon, authenticated;

-- Notes (like Google Keep) ------------------------------------------------------------------

create table if not exists public.mini_notes (
  id         uuid primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  title      text not null default '' check (char_length(title) <= 200),
  body       text not null default '' check (char_length(body) <= 20000),
  -- a checklist note: [{"t": "Milk", "d": false}, ...]
  checklist  jsonb check (checklist is null or (jsonb_typeof(checklist) = 'array' and jsonb_array_length(checklist) <= 200
                                                and pg_column_size(checklist) <= 40000)),
  color      text not null default '' check (color in ('', 'red', 'orange', 'yellow', 'green', 'teal', 'blue', 'purple', 'pink', 'brown', 'gray')),
  labels     text[] not null default '{}' check (cardinality(labels) <= 10),
  pinned     boolean not null default false,
  archived   boolean not null default false,
  reminder_at timestamptz,
  deleted    boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Tasks (with an optional date, so they show in the calendar) --------------------------------

create table if not exists public.mini_tasks (
  id         uuid primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  title      text not null check (char_length(btrim(title)) between 1 and 300),
  notes      text not null default '' check (char_length(notes) <= 2000),
  list       text not null default '' check (char_length(list) <= 40),
  due_on     date,
  due_time   time,
  priority   smallint not null default 0 check (priority between 0 and 2),
  done       boolean not null default false,
  done_at    timestamptz,
  deleted    boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Calendar events ----------------------------------------------------------------------------

create table if not exists public.mini_events (
  id         uuid primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  title      text not null check (char_length(btrim(title)) between 1 and 200),
  notes      text not null default '' check (char_length(notes) <= 2000),
  starts_on  date not null,
  ends_on    date check (ends_on is null or ends_on >= starts_on),
  start_time time,
  end_time   time,
  color      text not null default '' check (char_length(color) <= 10),
  repeat     text not null default 'none' check (repeat in ('none', 'weekly', 'monthly', 'yearly')),
  deleted    boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Wallet: accounts (cash, bKash, bank, card...) and the money that comes and goes --------------

create table if not exists public.wallet_accounts (
  id         uuid primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  name       text not null check (char_length(btrim(name)) between 1 and 40),
  kind       text not null default 'cash' check (kind in ('cash', 'mobile', 'bank', 'card', 'savings', 'other')),
  currency   text not null default 'BDT' check (currency ~ '^[A-Z]{3}$'),
  opening    numeric(14,2) not null default 0 check (abs(opening) < 1e12),
  color      text not null default '' check (char_length(color) <= 10),
  archived   boolean not null default false,
  deleted    boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.wallet_entries (
  id          uuid primary key,
  profile_id  uuid not null references public.profiles(id) on delete cascade,
  account_id  uuid not null references public.wallet_accounts(id) on delete cascade,
  kind        text not null check (kind in ('expense', 'income', 'transfer')),
  amount      numeric(14,2) not null check (amount > 0 and amount < 1e12),
  to_account_id uuid references public.wallet_accounts(id) on delete cascade,
  category    text not null default '' check (char_length(category) <= 40),
  note        text not null default '' check (char_length(note) <= 300),
  happened_on date not null default current_date,
  deleted     boolean not null default false,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  check ((kind = 'transfer') = (to_account_id is not null)),
  check (to_account_id is null or to_account_id <> account_id)
);

-- An entry's accounts must be the same person's.
create or replace function public.wallet_entry_check()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.wallet_accounts a where a.id = new.account_id and a.profile_id = new.profile_id)
     or (new.to_account_id is not null and not exists (
           select 1 from public.wallet_accounts a where a.id = new.to_account_id and a.profile_id = new.profile_id)) then
    raise exception 'wallet_account_not_yours' using errcode = 'P0001';
  end if;
  return new;
end;
$$;
revoke execute on function public.wallet_entry_check() from public, anon, authenticated;

-- Same rules for every mini-app table --------------------------------------------------------

do $$
declare t text; v_max int;
begin
  foreach t in array array['mini_notes', 'mini_tasks', 'mini_events', 'wallet_accounts', 'wallet_entries'] loop
    v_max := case t when 'wallet_entries' then 50000 when 'wallet_accounts' then 50 else 5000 end;
    execute format('create index if not exists %I on public.%I (profile_id, updated_at)', t || '_sync_idx', t);
    execute format('alter table public.%I enable row level security', t);
    execute format('drop trigger if exists %I on public.%I', t || '_touch', t);
    execute format('create trigger %I before insert or update on public.%I for each row execute function public.mini_touch()', t || '_touch', t);
    execute format('drop trigger if exists %I on public.%I', t || '_limit', t);
    execute format('create trigger %I before insert on public.%I for each row execute function public.mini_limit(%s)', t || '_limit', t, v_max);
    execute format('drop policy if exists "own rows only" on public.%I', t);
    execute format($p$create policy "own rows only" on public.%I for all to authenticated
                      using (public.owns(profile_id)) with check (public.owns(profile_id) and not public.is_banned())$p$, t);
    execute format('revoke all on public.%I from anon', t);
    execute format('revoke delete on public.%I from authenticated', t);   -- delete = set deleted
    execute format('grant select, insert, update on public.%I to authenticated', t);
  end loop;
end $$;

drop trigger if exists wallet_entries_check on public.wallet_entries;
create trigger wallet_entries_check before insert or update on public.wallet_entries
  for each row execute function public.wallet_entry_check();

-- Deleted rows are kept 60 days so every phone hears about it, then removed for good.
-- Called now and then by the apps (cheap: it only looks at the caller's own rows).
create or replace function public.mini_cleanup()
returns void language plpgsql security definer set search_path = public as $$
declare t text;
begin
  foreach t in array array['wallet_entries', 'mini_notes', 'mini_tasks', 'mini_events', 'wallet_accounts'] loop
    execute format('delete from public.%I where profile_id = public.me() and deleted and updated_at < now() - interval ''60 days''', t);
  end loop;
end;
$$;
revoke execute on function public.mini_cleanup() from public, anon;
grant execute on function public.mini_cleanup() to authenticated;

-- Birthdays for the Calendar app: same as update 057, but up to a year ahead.
-- Friends with a birthday today or in the next p_days days (at most a year, for the Calendar app), soonest first.
create or replace function public.friend_birthdays(p_days int default 7)
returns table (profile_id uuid, username text, display_name text, avatar_url text, next_birthday date, days_away int)
language sql stable security invoker set search_path = public as $$
  with today as (select (now() at time zone 'Asia/Dhaka')::date as d),
  friends as (
    select case when f.requester = public.me() then f.addressee else f.requester end as id
      from public.friendships f
     where f.status = 'accepted' and public.me() in (f.requester, f.addressee)
  ),
  b as (
    select p.id, p.username, p.display_name, p.avatar_url,
           case when public.birthday_in(pd.birthday, extract(year from t.d)::int) >= t.d
                then public.birthday_in(pd.birthday, extract(year from t.d)::int)
                else public.birthday_in(pd.birthday, extract(year from t.d)::int + 1) end as next_day,
           t.d as today
      from friends fr
      join public.profile_details pd on pd.profile_id = fr.id
       and pd.birthday is not null and pd.visibility in ('everyone', 'friends')
      join public.profiles p on p.id = fr.id
      cross join today t
  )
  select id, username, display_name, avatar_url, next_day, (next_day - today)::int
    from b
   where next_day - today <= least(greatest(coalesce(p_days, 7), 0), 366)
   order by next_day, display_name
   limit 500;
$$;
revoke execute on function public.friend_birthdays(int) from public, anon;
grant execute on function public.friend_birthdays(int) to authenticated;
