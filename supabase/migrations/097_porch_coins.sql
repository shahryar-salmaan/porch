-- 097: Porch coins, the groundwork. Points inside Porch, not money: they can't be bought, sold or
-- cashed out. The owner gives them out; friends can send them to each other. Safe to run more than once.
--
-- Every change is one row in coin_ledger and is never edited afterwards; coin_balances is the sum, kept
-- in the same transaction. The app can only read its own rows. Coins move only through these functions.

create table if not exists public.coin_balances (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  balance    bigint not null default 0 check (balance >= 0),
  updated_at timestamptz not null default now()
);
create table if not exists public.coin_ledger (
  id         bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles (id) on delete cascade,
  amount     bigint not null check (amount <> 0),
  kind       text not null check (kind in ('sent', 'received', 'given', 'taken')),
  other      uuid references public.profiles (id) on delete set null,
  note       text not null default '' check (char_length(note) <= 100),
  request_id uuid,                                  -- the same send tried twice counts once
  created_at timestamptz not null default now()
);
create index if not exists coin_ledger_profile_idx on public.coin_ledger (profile_id, id desc);
create unique index if not exists coin_ledger_request_idx on public.coin_ledger (profile_id, request_id) where request_id is not null;

alter table public.coin_balances enable row level security;
alter table public.coin_ledger enable row level security;
drop policy if exists "own coins" on public.coin_balances;
create policy "own coins" on public.coin_balances for select to authenticated using (public.owns(profile_id));
drop policy if exists "own coin history" on public.coin_ledger;
create policy "own coin history" on public.coin_ledger for select to authenticated using (public.owns(profile_id));
revoke all on public.coin_balances, public.coin_ledger from public, anon, authenticated;
grant select on public.coin_balances, public.coin_ledger to authenticated;

-- One movement on one profile. Only the functions below use it.
create or replace function porch_private.coin_move(p_profile uuid, p_amount bigint, p_kind text, p_other uuid, p_note text, p_request uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  insert into public.coin_balances (profile_id) values (p_profile) on conflict do nothing;
  update public.coin_balances set balance = balance + p_amount, updated_at = now()
   where profile_id = p_profile and balance + p_amount >= 0;
  if not found then raise exception 'not_enough_coins'; end if;
  insert into public.coin_ledger (profile_id, amount, kind, other, note, request_id)
  values (p_profile, p_amount, p_kind, p_other, left(trim(coalesce(p_note, '')), 100), p_request);
end;
$$;
revoke all on function porch_private.coin_move(uuid, bigint, text, uuid, text, uuid) from public, anon, authenticated;

-- Send coins to a friend. Gives back the new balance. p_request: made by the app, so a retry can't send twice.
create or replace function public.send_coins(p_to uuid, p_amount bigint, p_note text, p_request uuid)
returns bigint language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_request is null or p_amount is null or p_amount < 1 or p_amount > 100000 then raise exception 'bad_amount'; end if;
  -- both people's rows, always locked in the same order, so two sends at once can't get stuck
  insert into public.coin_balances (profile_id) select x from unnest(array[v_me, p_to]) x
    where exists (select 1 from public.profiles p where p.id = x) order by x on conflict do nothing;
  perform 1 from public.coin_balances where profile_id in (v_me, p_to) order by profile_id for update;
  if not exists (select 1 from public.coin_ledger where profile_id = v_me and request_id = p_request) then
    if p_to is null or p_to = v_me or not public.are_friends(v_me, p_to)
       or exists (select 1 from public.profiles where id = p_to and is_bot) then raise exception 'coins_friends_only'; end if;
    if (select count(*) from public.coin_ledger where profile_id = v_me and kind = 'sent' and created_at > now() - interval '1 day') >= 50 then
      raise exception 'rate_limited' using hint = 'coins';
    end if;
    perform porch_private.coin_move(v_me, -p_amount, 'sent', p_to, p_note, p_request);
    perform porch_private.coin_move(p_to, p_amount, 'received', v_me, p_note, null);
    perform public.give_notice(p_to, 'message', 'You got ' || p_amount || case when p_amount = 1 then ' Porch coin' else ' Porch coins' end,
      (select display_name from public.profiles where id = v_me) || ' sent you coins.'
        || case when trim(coalesce(p_note, '')) <> '' then E'\n\n"' || left(trim(p_note), 100) || '"' else '' end);
  end if;
  return (select balance from public.coin_balances where profile_id = v_me);
end;
$$;

-- Your balance and the last 100 movements, newest first.
create or replace function public.my_coins()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'balance', coalesce((select balance from public.coin_balances where profile_id = public.me()), 0),
    'history', coalesce((select json_agg(h order by h.id desc) from (
      select l.id, l.amount, l.kind, l.note, l.created_at, p.username as other_username, p.display_name as other_name, p.avatar_url as other_avatar
        from public.coin_ledger l left join public.profiles p on p.id = l.other
       where l.profile_id = public.me() order by l.id desc limit 100) h), '[]'));
$$;

-- The owner gives coins, or takes some back (a minus amount). The person is told; it's in the audit log.
create or replace function public.owner_give_coins(p_to uuid, p_amount bigint, p_note text, p_request uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_request is null or p_amount is null or p_amount = 0 or abs(p_amount) > 1000000 then raise exception 'bad_amount'; end if;
  if not exists (select 1 from public.profiles where id = p_to and not is_bot) then raise exception 'not_allowed'; end if;
  perform pg_advisory_xact_lock(hashtextextended(p_request::text, 97));
  if exists (select 1 from public.coin_ledger where profile_id = p_to and request_id = p_request) then return; end if;
  perform porch_private.coin_move(p_to, p_amount, case when p_amount > 0 then 'given' else 'taken' end, null, p_note, p_request);
  perform public.audit(case when p_amount > 0 then 'coins.given' else 'coins.taken' end, p_to, jsonb_build_object('amount', abs(p_amount), 'note', left(trim(coalesce(p_note, '')), 100)));
  if not public.owns(p_to) then
    perform public.give_notice(p_to, 'message', case when p_amount > 0 then 'You got ' || p_amount || ' Porch coins' else abs(p_amount) || ' Porch coins were taken back' end,
      case when p_amount > 0 then 'A gift from the Porch team.' else 'The Porch team took these coins back.' end
        || case when trim(coalesce(p_note, '')) <> '' then E'\n\n"' || left(trim(p_note), 100) || '"' else '' end);
  end if;
end;
$$;

-- For the owner: how many coins exist, and how many profiles have some.
create or replace function public.owner_coin_totals()
returns json language plpgsql stable security definer set search_path = public as $$
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  return (select json_build_object('coins', coalesce(sum(balance), 0), 'holders', count(*) filter (where balance > 0)) from public.coin_balances);
end;
$$;

revoke all on function public.send_coins(uuid, bigint, text, uuid), public.my_coins(), public.owner_give_coins(uuid, bigint, text, uuid), public.owner_coin_totals() from public, anon;
grant execute on function public.send_coins(uuid, bigint, text, uuid), public.my_coins(), public.owner_give_coins(uuid, bigint, text, uuid), public.owner_coin_totals() to authenticated;
