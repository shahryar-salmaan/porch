-- 074: chess with friends. The player who starts is white. The board is kept as FEN text and the
-- moves as a list ("e2e4 e7e5 ..."). The app knows the rules (legal moves, check, mate) and only
-- offers legal moves; the database checks it's your turn, that the move and position are well formed
-- and that the turn passes to the other side. Safe to run more than once.

alter table public.game_matches add column if not exists history text not null default '';
alter table public.game_matches drop constraint if exists game_matches_kind_check;
alter table public.game_matches add constraint game_matches_kind_check check (kind in ('tictactoe', 'four', 'chess'));

create or replace function public.game_start(p_other uuid, p_kind text)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_id uuid; v_chat uuid; v_rematch boolean;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind not in ('tictactoe', 'four', 'chess') then raise exception 'bad_game'; end if;
  if p_other = v_me or not public.are_friends(v_me, p_other) or public.blocked_either(v_me, p_other) then
    raise exception 'friends_only' using hint = 'You can play with your friends.';
  end if;
  -- one at a time per pair and kind: both players starting at once wait here for each other
  perform pg_advisory_xact_lock(hashtext('game:' || least(v_me, p_other)::text || greatest(v_me, p_other)::text || p_kind));
  select id into v_id from public.game_matches
   where kind = p_kind and status = 'playing'
     and ((x_id = v_me and o_id = p_other) or (x_id = p_other and o_id = v_me))
   order by created_at desc limit 1;
  if v_id is not null then return v_id; end if;
  if (select count(*) from public.game_matches where status = 'playing' and v_me in (x_id, o_id)) >= 20 then
    raise exception 'too_many_games' using hint = 'Finish a game first (at most 20 at a time).';
  end if;
  v_rematch := exists (select 1 from public.game_matches where kind = p_kind
                         and ((x_id = v_me and o_id = p_other) or (x_id = p_other and o_id = v_me)));
  insert into public.game_matches (kind, x_id, o_id, board)
  values (p_kind, v_me, p_other, case p_kind when 'tictactoe' then repeat('.', 9) when 'four' then repeat('.', 42)
                                   else 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1' end)
  returning id into v_id;
  begin
    v_chat := public.start_direct_chat(p_other);
    insert into public.messages (chat_id, sender_id, body)
    values (v_chat, v_me, '🎮 ' || case when v_rematch then 'Rematch! ' else 'Let''s play ' end
                          || case p_kind when 'tictactoe' then 'Tic-tac-toe' when 'chess' then 'chess' else 'Four in a row' end
                          || '! [game:' || v_id || ']');
  exception when others then null;    -- the game still starts if the message can't be sent
  end;
  return v_id;
end;
$$;
revoke execute on function public.game_start(uuid, text) from public, anon;
grant execute on function public.game_start(uuid, text) to authenticated;

-- A chess move: "e2e4" (or "e7e8q" to promote), the position after it, and "checkmate", "stalemate"
-- or "draw" when the move ends the game.
create or replace function public.game_chess_move(p_match uuid, p_uci text, p_fen text, p_result text default null)
returns public.game_matches language plpgsql security definer set search_path = public as $$
declare g public.game_matches; v_to int;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.kind <> 'chess' then raise exception 'bad_move'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if not public.owns(case g.turn when 'x' then g.x_id else g.o_id end) then raise exception 'not_your_turn'; end if;
  if p_uci !~ '^[a-h][1-8][a-h][1-8][qrbn]?$' then raise exception 'bad_move'; end if;
  -- a well-formed position, with the other side to move
  if p_fen is null or char_length(p_fen) > 100
     or p_fen !~ '^([pnbrqkPNBRQK1-8]{1,8}/){7}[pnbrqkPNBRQK1-8]{1,8} [wb] (-|[KQkq]{1,4}) (-|[a-h][36]) [0-9]+ [0-9]+$'
     or split_part(p_fen, ' ', 2) <> (case g.turn when 'x' then 'b' else 'w' end) then
    raise exception 'bad_move';
  end if;
  if p_result is not null and p_result not in ('checkmate', 'stalemate', 'draw') then raise exception 'bad_move'; end if;
  v_to := (8 - (substr(p_uci, 4, 1))::int) * 8 + (ascii(substr(p_uci, 3, 1)) - ascii('a'));
  update public.game_matches set
    board = p_fen, history = ltrim(history || ' ' || p_uci), moves = g.moves + 1, last_cell = v_to, updated_at = now(),
    turn = case g.turn when 'x' then 'o' else 'x' end,
    status = case p_result when 'checkmate' then 'won' when 'stalemate' then 'draw' when 'draw' then 'draw' else 'playing' end,
    winner = case when p_result = 'checkmate' then case g.turn when 'x' then g.x_id else g.o_id end end
  where id = p_match returning * into g;
  return g;
end;
$$;
revoke execute on function public.game_chess_move(uuid, text, text, text) from public, anon;
grant execute on function public.game_chess_move(uuid, text, text, text) to authenticated;

-- The square-and-column move function is for tic-tac-toe and four in a row only.
create or replace function public.game_move(p_match uuid, p_cell int)
returns public.game_matches language plpgsql security definer set search_path = public as $$
declare g public.game_matches; v_cell int; v_res text; r int;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.kind not in ('tictactoe', 'four') then raise exception 'bad_move'; end if;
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
