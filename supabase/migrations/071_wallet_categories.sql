-- 071: Wallet categories you choose. Add your own (name + emoji), hide built-in ones you don't use,
-- change a built-in one's emoji, and give any category a monthly budget. Synced like the other
-- mini-app tables (offline first, deleted = true then cleaned up). Safe to run more than once.

create table if not exists public.wallet_categories (
  id         uuid primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  kind       text not null check (kind in ('expense', 'income')),
  name       text not null check (char_length(btrim(name)) between 1 and 40),
  emoji      text not null default '' check (char_length(emoji) <= 16),
  hidden     boolean not null default false,
  budget     numeric(14,2) check (budget is null or (budget > 0 and budget < 1e12)),
  position   int not null default 0,
  deleted    boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

do $$
declare t text := 'wallet_categories';
begin
  execute format('create index if not exists %I on public.%I (profile_id, updated_at)', t || '_sync_idx', t);
  execute format('alter table public.%I enable row level security', t);
  execute format('drop trigger if exists %I on public.%I', t || '_touch', t);
  execute format('create trigger %I before insert or update on public.%I for each row execute function public.mini_touch()', t || '_touch', t);
  execute format('drop trigger if exists %I on public.%I', t || '_limit', t);
  execute format('create trigger %I before insert on public.%I for each row execute function public.mini_limit(%s)', t || '_limit', t, 200);
  execute format('drop policy if exists "own rows only" on public.%I', t);
  execute format($p$create policy "own rows only" on public.%I for all to authenticated
                    using (public.owns(profile_id)) with check (public.owns(profile_id) and not public.is_banned())$p$, t);
  execute format('revoke all on public.%I from anon', t);
  execute format('revoke delete on public.%I from authenticated', t);
  execute format('grant select, insert, update on public.%I to authenticated', t);
end $$;

create or replace function public.mini_cleanup()
returns void language plpgsql security definer set search_path = public as $$
declare t text;
begin
  foreach t in array array['wallet_entries', 'mini_notes', 'mini_tasks', 'mini_events', 'wallet_accounts', 'wallet_categories'] loop
    execute format('delete from public.%I where profile_id = public.me() and deleted and updated_at < now() - interval ''60 days''', t);
  end loop;
end;
$$;
revoke execute on function public.mini_cleanup() from public, anon;
grant execute on function public.mini_cleanup() to authenticated;
