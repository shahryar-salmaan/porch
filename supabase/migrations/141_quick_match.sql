-- 141: Quick match, and quick words in a game.
-- - "Play now" finds someone who is waiting for the same game, so nobody has to be invited.
--   Never someone in a block with you, never another profile of your own account.
-- - In such a game the two can send each other only ready-made lines (game_say), no words of their own.
-- - Someone who walks away: after two minutes without a move the other may end the game and win.
-- While waiting the app asks every few seconds: the queue holds only who is waiting now, so that's cheap.
-- Safe to run more than once.

alter table public.game_matches add column if not exists quick boolean not null default false;
alter table public.game_matches add column if not exists said jsonb;      -- the last ready-made line: {by, say, at}
alter table public.ludo_games add column if not exists quick boolean not null default false;
alter table public.ludo_games add column if not exists said jsonb;

create table if not exists public.game_queue (
  profile_id uuid primary key references public.profiles(id) on delete cascade,
  kind       text not null check (kind in ('tictactoe', 'four', 'chess', 'ludo')),
  since      timestamptz not null default now(),
  seen_at    timestamptz not null default now(),   -- the last time the app asked: gone quiet = not waiting
  match_id   uuid                                  -- the game that was found
);
alter table public.game_queue enable row level security;
drop policy if exists "your own place" on public.game_queue;
create policy "your own place" on public.game_queue for select to authenticated using (public.owns(profile_id));
revoke all on public.game_queue from anon, authenticated;    -- only through the functions below

-- Look for a game. Returns its id, or null while nobody else is waiting (ask again in a few seconds).
-- p_new: a new search, so a game found by an earlier one is forgotten.
create or replace function public.game_find(p_kind text, p_new boolean default false)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_row public.game_queue; v_other uuid; v_first uuid; v_second uuid; v_id uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind is null or p_kind not in ('tictactoe', 'four', 'chess', 'ludo') then raise exception 'bad_game'; end if;
  -- one search at a time per game, so two people can't both take the same third one
  perform pg_advisory_xact_lock(hashtext('game_find:' || p_kind));
  select * into v_row from public.game_queue where profile_id = v_me for update;
  if v_row.match_id is not null and v_row.kind = p_kind and not p_new then return v_row.match_id; end if;
  if (select count(*) from public.game_matches where quick and status = 'playing' and v_me in (x_id, o_id))
     + (select count(*) from public.ludo_games where quick and status = 'playing' and players @> array[v_me] and not (v_me = any (out_players))) >= 5 then
    raise exception 'too_many_games' using hint = 'Finish one of your quick matches first (at most 5 at a time).';
  end if;
  delete from public.game_queue where seen_at < now() - interval '1 hour';

  select q.profile_id into v_other from public.game_queue q
   where q.kind = p_kind and q.match_id is null and q.profile_id <> v_me
     and q.seen_at > now() - interval '12 seconds'
     and not public.blocked_either(v_me, q.profile_id)
     and not exists (select 1 from public.profile_owners a where a.profile_id = q.profile_id and a.owner_id = auth.uid())
     and not exists (select 1 from public.profile_owners a join public.banned_accounts b on b.owner_id = a.owner_id
                      where a.profile_id = q.profile_id and (b.until is null or b.until > now()))
   order by q.since limit 1 for update of q skip locked;

  if v_other is null then
    insert into public.game_queue (profile_id, kind) values (v_me, p_kind)
    on conflict (profile_id) do update set
      since = case when p_new or game_queue.kind <> excluded.kind or game_queue.match_id is not null
                        or game_queue.seen_at < now() - interval '12 seconds' then now() else game_queue.since end,
      kind = excluded.kind, seen_at = now(), match_id = null;
    return null;
  end if;

  -- who starts is luck
  if random() < 0.5 then v_first := v_me; v_second := v_other; else v_first := v_other; v_second := v_me; end if;
  if p_kind = 'ludo' then
    insert into public.ludo_games (players, seats, pieces, created_by, quick)
    values (array[v_first, v_second], array[0, 2], array_fill(-1, array[8]), v_me, true) returning id into v_id;
  else
    insert into public.game_matches (kind, x_id, o_id, board, quick)
    values (p_kind, v_first, v_second, case p_kind when 'tictactoe' then repeat('.', 9) when 'four' then repeat('.', 42)
                                         else 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1' end, true) returning id into v_id;
  end if;
  update public.game_queue set match_id = v_id where profile_id = v_other;
  insert into public.game_queue (profile_id, kind, match_id) values (v_me, p_kind, v_id)
  on conflict (profile_id) do update set kind = excluded.kind, match_id = excluded.match_id, seen_at = now();
  return v_id;
end;
$$;
revoke execute on function public.game_find(text, boolean) from public, anon;
grant execute on function public.game_find(text, boolean) to authenticated;

-- Stop waiting. If a game was found in that same moment, its id comes back.
create or replace function public.game_find_stop()
returns uuid language plpgsql security definer set search_path = public as $$
declare v_id uuid;
begin
  delete from public.game_queue where profile_id = public.me() returning match_id into v_id;
  return v_id;
end;
$$;
revoke execute on function public.game_find_stop() from public, anon;
grant execute on function public.game_find_stop() to authenticated;

-- A ready-made line in a quick match; the apps have the words. updated_at stays: it counts moves.
create or replace function public.game_say(p_game uuid, p_say text)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid; v_other uuid; v_said jsonb; v_new jsonb; v_ludo boolean := false;
begin
  if public.is_banned() then raise exception 'not_allowed'; end if;
  if p_say is null or p_say not in ('hi', 'good_luck', 'good_move', 'oops', 'haha', 'wow', 'your_turn', 'good_game', 'again') then
    raise exception 'bad_line';
  end if;
  select case when public.owns(x_id) then x_id when public.owns(o_id) then o_id end,
         case when public.owns(x_id) then o_id else x_id end, said
    into v_me, v_other, v_said from public.game_matches where id = p_game and quick for update;
  if not found then
    v_ludo := true;
    select (select p from unnest(players) p where public.owns(p) limit 1),
           (select p from unnest(players) p where not public.owns(p) limit 1), said
      into v_me, v_other, v_said from public.ludo_games where id = p_game and quick for update;
  end if;
  if v_me is null or public.blocked_either(v_me, v_other) then raise exception 'not_allowed'; end if;
  if v_said ->> 'by' = v_me::text and (v_said ->> 'at')::timestamptz > now() - interval '1.5 seconds' then
    raise exception 'slow_down' using hint = 'One at a time.';
  end if;
  v_new := jsonb_build_object('by', v_me, 'say', p_say, 'at', now());
  if v_ludo then update public.ludo_games set said = v_new where id = p_game;
  else update public.game_matches set said = v_new where id = p_game; end if;
end;
$$;
revoke execute on function public.game_say(uuid, text) from public, anon;
grant execute on function public.game_say(uuid, text) to authenticated;

-- The other one left a quick match (their turn, no move for two minutes): you win,
-- or nobody does when they never moved at all.
create or replace function public.game_claim(p_game uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.game_matches; l public.ludo_games; v_me uuid;
begin
  select * into g from public.game_matches where id = p_game and quick for update;
  if g.id is not null then
    v_me := case when public.owns(g.x_id) then g.x_id when public.owns(g.o_id) then g.o_id end;
    if v_me is null then raise exception 'not_allowed'; end if;
    if g.status <> 'playing' then return; end if;
    if (case g.turn when 'x' then g.x_id else g.o_id end) = v_me or g.updated_at > now() - interval '2 minutes' then
      raise exception 'too_early' using hint = 'They still have time to move.';
    end if;
    update public.game_matches set status = case when g.moves < 2 then 'cancelled' else 'resigned' end,
      winner = case when g.moves < 2 then null else v_me end, updated_at = now() where id = p_game;
    return;
  end if;
  select * into l from public.ludo_games where id = p_game and quick for update;
  select p into v_me from unnest(l.players) p where public.owns(p) limit 1;
  if l.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if l.status <> 'playing' then return; end if;
  if l.players[l.turn + 1] = v_me or l.updated_at > now() - interval '2 minutes' then
    raise exception 'too_early' using hint = 'They still have time to move.';
  end if;
  update public.ludo_games set status = case when l.moves < 2 then 'cancelled' else 'won' end,
    winner = case when l.moves < 2 then null else v_me end,
    out_players = l.out_players || l.players[l.turn + 1], updated_at = now() where id = p_game;
end;
$$;
revoke execute on function public.game_claim(uuid) from public, anon;
grant execute on function public.game_claim(uuid) to authenticated;

notify pgrst, 'reload schema';
