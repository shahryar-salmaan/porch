-- 065: mini games with friends: Tic-tac-toe and Four in a row. The database checks every
-- move (whose turn it is, that the square is free, who won), so nobody can cheat by changing
-- the app. Only the two players can see a game. Safe to run more than once.
--
-- Boards are text, one character per square: '.' empty, 'x' first player, 'o' second.
--   tictactoe: 9 squares, row by row.
--   four:      7 columns x 6 rows = 42 squares, row by row from the top; a move names a column.

create table if not exists public.game_matches (
  id         uuid primary key default gen_random_uuid(),
  kind       text not null check (kind in ('tictactoe', 'four')),
  x_id       uuid not null references public.profiles(id) on delete cascade,
  o_id       uuid not null references public.profiles(id) on delete cascade,
  board      text not null,
  turn       char(1) not null default 'x' check (turn in ('x', 'o')),
  status     text not null default 'playing' check (status in ('playing', 'won', 'draw', 'resigned')),
  winner     uuid,
  moves      int not null default 0,
  last_cell  int,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  check (x_id <> o_id)
);
create index if not exists game_matches_x_idx on public.game_matches (x_id, updated_at desc);
create index if not exists game_matches_o_idx on public.game_matches (o_id, updated_at desc);
alter table public.game_matches enable row level security;
drop policy if exists "players see their games" on public.game_matches;
create policy "players see their games" on public.game_matches for select to authenticated
  using (public.owns(x_id) or public.owns(o_id));
revoke all on public.game_matches from anon, authenticated;
grant select on public.game_matches to authenticated;     -- changes only through the functions below

-- Who has won: 'x', 'o', 'draw', or null while the game goes on.
create or replace function public.game_result(p_kind text, p_board text)
returns text language plpgsql immutable set search_path = public as $$
declare
  w int; h int; need int; r int; c int; k int; d int;
  dr int[] := array[0, 1, 1, 1]; dc int[] := array[1, 0, 1, -1];
  ch text; ok boolean;
begin
  if p_kind = 'tictactoe' then w := 3; h := 3; need := 3; else w := 7; h := 6; need := 4; end if;
  for r in 0 .. h - 1 loop
    for c in 0 .. w - 1 loop
      ch := substr(p_board, r * w + c + 1, 1);
      continue when ch = '.';
      for d in 1 .. 4 loop
        ok := true;
        for k in 1 .. need - 1 loop
          if r + dr[d] * k not between 0 and h - 1 or c + dc[d] * k not between 0 and w - 1
             or substr(p_board, (r + dr[d] * k) * w + (c + dc[d] * k) + 1, 1) <> ch then
            ok := false; exit;
          end if;
        end loop;
        if ok then return ch; end if;
      end loop;
    end loop;
  end loop;
  if position('.' in p_board) = 0 then return 'draw'; end if;
  return null;
end;
$$;
grant execute on function public.game_result(text, text) to authenticated;

-- Challenge a friend: starts a game (you go first) and tells them in your chat.
create or replace function public.game_start(p_other uuid, p_kind text)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_id uuid; v_chat uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind not in ('tictactoe', 'four') then raise exception 'bad_game'; end if;
  if p_other = v_me or not public.are_friends(v_me, p_other) or public.blocked_either(v_me, p_other) then
    raise exception 'friends_only' using hint = 'You can play with your friends.';
  end if;
  if (select count(*) from public.game_matches where status = 'playing' and v_me in (x_id, o_id)) >= 20 then
    raise exception 'too_many_games' using hint = 'Finish a game first (at most 20 at a time).';
  end if;
  insert into public.game_matches (kind, x_id, o_id, board)
  values (p_kind, v_me, p_other, repeat('.', case p_kind when 'tictactoe' then 9 else 42 end))
  returning id into v_id;
  -- the invitation is a normal message, so it arrives like any other (with a notification)
  begin
    v_chat := public.start_direct_chat(p_other);
    insert into public.messages (chat_id, sender_id, body)
    values (v_chat, v_me, '🎮 Let''s play ' || case p_kind when 'tictactoe' then 'Tic-tac-toe' else 'Four in a row' end
                          || '! Open Apps → Games to make your move.');
  exception when others then null;    -- the game still starts if the message can't be sent
  end;
  return v_id;
end;
$$;
revoke execute on function public.game_start(uuid, text) from public, anon;
grant execute on function public.game_start(uuid, text) to authenticated;

-- Make a move: a square (tictactoe, 0-8) or a column (four, 0-6).
create or replace function public.game_move(p_match uuid, p_cell int)
returns public.game_matches language plpgsql security definer set search_path = public as $$
declare g public.game_matches; v_cell int; v_res text; r int;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if not public.owns(case g.turn when 'x' then g.x_id else g.o_id end) then raise exception 'not_your_turn'; end if;
  if g.kind = 'tictactoe' then
    if p_cell not between 0 and 8 or substr(g.board, p_cell + 1, 1) <> '.' then raise exception 'bad_move'; end if;
    v_cell := p_cell;
  else
    if p_cell not between 0 and 6 then raise exception 'bad_move'; end if;
    v_cell := null;
    for r in reverse 5 .. 0 loop                 -- drops to the lowest free square
      if substr(g.board, r * 7 + p_cell + 1, 1) = '.' then v_cell := r * 7 + p_cell; exit; end if;
    end loop;
    if v_cell is null then raise exception 'column_full'; end if;
  end if;
  g.board := overlay(g.board placing g.turn from v_cell + 1 for 1);
  v_res := public.game_result(g.kind, g.board);
  update public.game_matches set
    board = g.board, moves = g.moves + 1, last_cell = v_cell, updated_at = now(),
    turn = case g.turn when 'x' then 'o' else 'x' end,
    status = case when v_res is null then 'playing' when v_res = 'draw' then 'draw' else 'won' end,
    winner = case v_res when 'x' then g.x_id when 'o' then g.o_id end
  where id = p_match returning * into g;
  return g;
end;
$$;
revoke execute on function public.game_move(uuid, int) from public, anon;
grant execute on function public.game_move(uuid, int) to authenticated;

-- Give up: the other player wins.
create or replace function public.game_resign(p_match uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.game_matches;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then return; end if;
  update public.game_matches set status = 'resigned', updated_at = now(),
    winner = case when public.owns(g.x_id) then g.o_id else g.x_id end
  where id = p_match;
end;
$$;
revoke execute on function public.game_resign(uuid) from public, anon;
grant execute on function public.game_resign(uuid) to authenticated;
