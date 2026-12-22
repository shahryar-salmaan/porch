-- 077: Streaks, a private mini app for people quitting something (an addiction or a habit).
-- Each streak counts the time since it started or since the last relapse. A relapse or a daily
-- check-in is a log row, so the phone can show the history: attempts, longest streak, clean days.
-- Like the other mini apps: private to its owner (staff included), synced by updated_at,
-- deleted = true then removed after 60 days. Safe to run more than once.

create table if not exists public.mini_streaks (
  id            uuid primary key,
  profile_id    uuid not null references public.profiles(id) on delete cascade,
  name          text not null check (char_length(btrim(name)) between 1 and 60),
  emoji         text not null default '' check (char_length(emoji) <= 16),
  started_at    timestamptz not null,
  -- "why I'm quitting", shown when it gets hard
  reason        text not null default '' check (char_length(reason) <= 1000),
  goal_days     int check (goal_days is null or goal_days between 1 and 3650),
  -- what it cost a day (cigarettes, for example), to show the money saved
  daily_cost    numeric(10,2) check (daily_cost is null or (daily_cost > 0 and daily_cost < 1e8)),
  -- a daily check-in reminder at this time (phone's own time zone)
  reminder_time time,
  color         text not null default '' check (char_length(color) <= 10),
  archived      boolean not null default false,
  position      int not null default 0,
  deleted       boolean not null default false,
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now()
);

create table if not exists public.mini_streak_logs (
  id          uuid primary key,
  profile_id  uuid not null references public.profiles(id) on delete cascade,
  streak_id   uuid not null references public.mini_streaks(id) on delete cascade,
  kind        text not null check (kind in ('relapse', 'checkin')),
  happened_at timestamptz not null,
  mood        smallint check (mood is null or mood between 1 and 5),
  urge        smallint check (urge is null or urge between 0 and 10),
  note        text not null default '' check (char_length(note) <= 1000),
  deleted     boolean not null default false,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now()
);

-- A log belongs to one of the same person's streaks, and isn't in the future.
create or replace function public.streak_log_check()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.mini_streaks s where s.id = new.streak_id and s.profile_id = new.profile_id) then
    raise exception 'streak_not_yours' using errcode = 'P0001';
  end if;
  if new.happened_at > now() + interval '1 day' then   -- a day of slack for phone clocks
    raise exception 'streak_log_in_future' using errcode = 'P0001';
  end if;
  return new;
end;
$$;
revoke execute on function public.streak_log_check() from public, anon, authenticated;

do $$
declare t text; v_max int;
begin
  foreach t in array array['mini_streaks', 'mini_streak_logs'] loop
    v_max := case t when 'mini_streaks' then 50 else 20000 end;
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

create index if not exists mini_streak_logs_streak_idx on public.mini_streak_logs (streak_id);

drop trigger if exists mini_streak_logs_check on public.mini_streak_logs;
create trigger mini_streak_logs_check before insert or update on public.mini_streak_logs
  for each row execute function public.streak_log_check();

create or replace function public.mini_cleanup()
returns void language plpgsql security definer set search_path = public as $$
declare t text;
begin
  foreach t in array array['wallet_entries', 'mini_notes', 'mini_tasks', 'mini_events', 'wallet_accounts', 'wallet_categories',
                           'mini_streak_logs', 'mini_streaks'] loop
    execute format('delete from public.%I where profile_id = public.me() and deleted and updated_at < now() - interval ''60 days''', t);
  end loop;
end;
$$;
revoke execute on function public.mini_cleanup() from public, anon;
grant execute on function public.mini_cleanup() to authenticated;
