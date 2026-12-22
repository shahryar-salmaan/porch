-- 091: Ludo is back, with a new, clearer design in the app (the owner's request).
-- The same rules and checks as 075 (dropped by 076). Safe to run more than once.
--
-- Ludo with 2 to 4 friends. The database rolls the dice and checks every move, so nobody can
-- choose their numbers or move a piece that may not move.
--
-- Each player has a seat (0 = red, 1 = green, 2 = yellow, 3 = blue; with two players, red and
-- yellow). A piece is at -1 (in its yard), 0..50 (on the shared track, counted from the player's own
-- start square), 51..55 (its own home column) or 56 (home). Square 0 of seat s is track square 13*s.
-- A 6 brings a piece out. Landing on another player's piece sends it back to its yard, except on the
-- safe squares (the four start squares and the four stars). A 6, a capture or bringing a piece home
-- gives another roll; a third 6 in a row loses the turn. The first to bring all four pieces home wins.


create table if not exists public.ludo_games (
  id          uuid primary key default gen_random_uuid(),
  players     uuid[] not null,                 -- profile ids, in seat order of play
  seats       int[] not null,                  -- the colour of each player
  pieces      int[] not null,                  -- 4 per player, in the same order
  turn        int not null default 0,          -- index into players
  dice        int,                             -- rolled and waiting for a move; null = roll next
  last_roll   int,
  last_by     int,
  sixes       int not null default 0,
  out_players uuid[] not null default '{}',    -- gave up
  status      text not null default 'playing' check (status in ('playing', 'won', 'cancelled')),
  winner      uuid,
  moves       int not null default 0,
  last_move   text,                            -- "seat:piece:from:to" for the app to animate
  hidden_by   uuid[] not null default '{}',
  created_by  uuid not null,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  check (cardinality(players) between 2 and 4 and cardinality(seats) = cardinality(players)
         and cardinality(pieces) = 4 * cardinality(players))
);
create index if not exists ludo_games_players on public.ludo_games using gin (players);
alter table public.ludo_games enable row level security;
drop policy if exists "players see their ludo games" on public.ludo_games;
create policy "players see their ludo games" on public.ludo_games for select to authenticated
  using (players && array(select public.my_profile_ids()));
-- all changes go through the functions below
revoke insert, update, delete on public.ludo_games from anon, authenticated;
grant select on public.ludo_games to authenticated;

create or replace function public.ludo_safe(p_global int) returns boolean language sql immutable set search_path = '' as $$
  select p_global in (0, 8, 13, 21, 26, 34, 39, 47);
$$;
revoke execute on function public.ludo_safe(int) from public, anon;

-- Which of the player's pieces (0..3) can move with this roll.
create or replace function public.ludo_movable(p_pieces int[], p_player int, p_dice int)
returns int[] language sql immutable set search_path = '' as $$
  select coalesce(array_agg(k order by k), '{}') from generate_series(0, 3) k
   where (p_pieces[p_player * 4 + k + 1] = -1 and p_dice = 6)
      or (p_pieces[p_player * 4 + k + 1] >= 0 and p_pieces[p_player * 4 + k + 1] + p_dice <= 56);
$$;
revoke execute on function public.ludo_movable(int[], int, int) from public, anon;

-- The next player still in the game after index p_from.
create or replace function public.ludo_next(g public.ludo_games, p_from int)
returns int language plpgsql immutable set search_path = '' as $$
declare n int := cardinality(g.players); i int;
begin
  for step in 1 .. n loop
    i := (p_from + step) % n;
    if not (g.players[i + 1] = any (g.out_players)) then return i; end if;
  end loop;
  return p_from;
end;
$$;
revoke execute on function public.ludo_next(public.ludo_games, int) from public, anon;

create or replace function public.ludo_start(p_friends uuid[])
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_id uuid; v_chat uuid; f uuid; v_players uuid[]; v_seats int[];
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select array_agg(distinct x) into p_friends from unnest(p_friends) x where x is not null and x <> v_me;
  if coalesce(cardinality(p_friends), 0) not between 1 and 3 then
    raise exception 'bad_game' using hint = 'Pick 1 to 3 friends.';
  end if;
  foreach f in array p_friends loop
    if not public.are_friends(v_me, f) or public.blocked_either(v_me, f) then
      raise exception 'friends_only' using hint = 'You can play with your friends.';
    end if;
  end loop;
  if (select count(*) from public.ludo_games where status = 'playing' and v_me = any (players)) >= 10 then
    raise exception 'too_many_games' using hint = 'Finish a game first (at most 10 Ludo games at a time).';
  end if;
  v_players := v_me || p_friends;
  v_seats := case cardinality(v_players) when 2 then array[0, 2] when 3 then array[0, 1, 2] else array[0, 1, 2, 3] end;
  insert into public.ludo_games (players, seats, pieces, created_by)
  values (v_players, v_seats, array_fill(-1, array[4 * cardinality(v_players)]), v_me)
  returning id into v_id;
  foreach f in array p_friends loop
    begin
      v_chat := public.start_direct_chat(f);
      insert into public.messages (chat_id, sender_id, body)
      values (v_chat, v_me, '🎲 Let''s play Ludo! [game:' || v_id || ']');
    exception when others then null;    -- the game still starts if a message can't be sent
    end;
  end loop;
  return v_id;
end;
$$;
revoke execute on function public.ludo_start(uuid[]) from public, anon;
grant execute on function public.ludo_start(uuid[]) to authenticated;

-- Roll the dice (your turn, nothing rolled yet). With no piece that can move, the turn passes.
create or replace function public.ludo_roll(p_game uuid)
returns public.ludo_games language plpgsql security definer set search_path = public as $$
declare g public.ludo_games; v_d int; v_can int[];
begin
  select * into g from public.ludo_games where id = p_game for update;
  if g.id is null or not exists (select 1 from unnest(g.players) p where public.owns(p)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if not public.owns(g.players[g.turn + 1]) then raise exception 'not_your_turn'; end if;
  if g.dice is not null then raise exception 'move_first' using hint = 'Move a piece first.'; end if;
  v_d := 1 + floor(random() * 6)::int;
  v_can := public.ludo_movable(g.pieces, g.turn, v_d);
  if v_d = 6 and g.sixes >= 2 then
    -- a third six in a row: the turn passes
    update public.ludo_games set last_roll = v_d, last_by = g.turn, sixes = 0, dice = null,
      turn = public.ludo_next(g, g.turn), updated_at = now(), last_move = null
     where id = p_game returning * into g;
  elsif cardinality(v_can) = 0 then
    update public.ludo_games set last_roll = v_d, last_by = g.turn, sixes = 0, dice = null,
      turn = public.ludo_next(g, g.turn), updated_at = now(), last_move = null
     where id = p_game returning * into g;
  else
    update public.ludo_games set last_roll = v_d, last_by = g.turn, dice = v_d,
      sixes = case when v_d = 6 then g.sixes + 1 else 0 end, updated_at = now(), last_move = null
     where id = p_game returning * into g;
  end if;
  return g;
end;
$$;
revoke execute on function public.ludo_roll(uuid) from public, anon;
grant execute on function public.ludo_roll(uuid) to authenticated;

-- Move one of your pieces (0..3) by the dice you rolled.
create or replace function public.ludo_move(p_game uuid, p_piece int)
returns public.ludo_games language plpgsql security definer set search_path = public as $$
declare
  g public.ludo_games; n int; i int; v_from int; v_to int; v_global int; v_other int;
  v_pieces int[]; v_captured boolean := false; v_again boolean; v_won boolean;
begin
  select * into g from public.ludo_games where id = p_game for update;
  if g.id is null or not exists (select 1 from unnest(g.players) p where public.owns(p)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if not public.owns(g.players[g.turn + 1]) then raise exception 'not_your_turn'; end if;
  if g.dice is null then raise exception 'roll_first'; end if;
  if p_piece is null or not (p_piece = any (public.ludo_movable(g.pieces, g.turn, g.dice))) then raise exception 'bad_move'; end if;
  n := cardinality(g.players);
  v_pieces := g.pieces;
  v_from := v_pieces[g.turn * 4 + p_piece + 1];
  v_to := case when v_from = -1 then 0 else v_from + g.dice end;
  v_pieces[g.turn * 4 + p_piece + 1] := v_to;
  -- capture on the shared track, not on a safe square
  if v_to <= 50 then
    v_global := (g.seats[g.turn + 1] * 13 + v_to) % 52;
    if not public.ludo_safe(v_global) then
      for i in 0 .. n - 1 loop
        continue when i = g.turn;
        for k in 0 .. 3 loop
          v_other := v_pieces[i * 4 + k + 1];
          if v_other between 0 and 50 and (g.seats[i + 1] * 13 + v_other) % 52 = v_global then
            v_pieces[i * 4 + k + 1] := -1; v_captured := true;
          end if;
        end loop;
      end loop;
    end if;
  end if;
  v_won := (select bool_and(v_pieces[g.turn * 4 + k + 1] = 56) from generate_series(0, 3) k);
  v_again := g.dice = 6 or v_captured or v_to = 56;
  update public.ludo_games set
    pieces = v_pieces, dice = null, moves = g.moves + 1, updated_at = now(),
    last_move = g.seats[g.turn + 1] || ':' || p_piece || ':' || v_from || ':' || v_to,
    status = case when v_won then 'won' else 'playing' end,
    winner = case when v_won then g.players[g.turn + 1] end,
    turn = case when v_won or v_again then g.turn else public.ludo_next(g, g.turn) end,
    sixes = case when v_again and not v_won then g.sixes else 0 end
  where id = p_game returning * into g;
  return g;
end;
$$;
revoke execute on function public.ludo_move(uuid, int) from public, anon;
grant execute on function public.ludo_move(uuid, int) to authenticated;

-- Leave a game. Before anyone has moved, the game is cancelled; otherwise you're out, and when one
-- player is left, they win. If it was your turn, it passes.
create or replace function public.ludo_leave(p_game uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.ludo_games; v_me uuid; v_left uuid[];
begin
  select * into g from public.ludo_games where id = p_game for update;
  select p into v_me from unnest(g.players) p where public.owns(p) limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' or v_me = any (g.out_players) then return; end if;
  if g.moves = 0 then
    update public.ludo_games set status = 'cancelled', updated_at = now() where id = p_game;
    return;
  end if;
  g.out_players := g.out_players || v_me;
  v_left := array(select p from unnest(g.players) p where not (p = any (g.out_players)));
  update public.ludo_games set
    out_players = g.out_players, updated_at = now(),
    status = case when cardinality(v_left) = 1 then 'won' else 'playing' end,
    winner = case when cardinality(v_left) = 1 then v_left[1] end,
    dice = case when g.players[g.turn + 1] = v_me then null else g.dice end,
    sixes = case when g.players[g.turn + 1] = v_me then 0 else g.sixes end,
    turn = case when g.players[g.turn + 1] = v_me then public.ludo_next(g, g.turn) else g.turn end
  where id = p_game;
end;
$$;
revoke execute on function public.ludo_leave(uuid) from public, anon;
grant execute on function public.ludo_leave(uuid) to authenticated;

-- A player who hasn't played for 12 hours can be skipped by the others, so a game never gets stuck.
create or replace function public.ludo_skip(p_game uuid)
returns public.ludo_games language plpgsql security definer set search_path = public as $$
declare g public.ludo_games;
begin
  select * into g from public.ludo_games where id = p_game for update;
  if g.id is null or not exists (select 1 from unnest(g.players) p where public.owns(p)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if g.updated_at > now() - interval '12 hours' then raise exception 'too_soon' using hint = 'You can skip a player after 12 hours.'; end if;
  update public.ludo_games set dice = null, sixes = 0, turn = public.ludo_next(g, g.turn), updated_at = now(), last_move = null
   where id = p_game returning * into g;
  return g;
end;
$$;
revoke execute on function public.ludo_skip(uuid) from public, anon;
grant execute on function public.ludo_skip(uuid) to authenticated;

-- Remove a finished game from your list (or put it back).
create or replace function public.ludo_hide(p_game uuid, p_hide boolean default true)
returns void language plpgsql security definer set search_path = public as $$
declare g public.ludo_games; v_me uuid;
begin
  select * into g from public.ludo_games where id = p_game for update;
  select p into v_me from unnest(g.players) p where public.owns(p) limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status = 'playing' and not (v_me = any (g.out_players)) then
    raise exception 'game_still_playing' using hint = 'Finish or leave the game first.';
  end if;
  update public.ludo_games
     set hidden_by = case when p_hide then array(select distinct unnest(hidden_by || v_me)) else array_remove(hidden_by, v_me) end
   where id = p_game;
end;
$$;
revoke execute on function public.ludo_hide(uuid, boolean) from public, anon;
grant execute on function public.ludo_hide(uuid, boolean) to authenticated;
