-- 150: a post in a story, and Coin matches in chess.
-- 1. A story can carry a post: tapping "View post" opens it. When the post is deleted, the story goes too.
-- 2. The database now knows the rules of chess: every move must be allowed, and the position, checkmate and draws come from
--    here, not from the app (what the app sends about them is ignored). So nobody can fake a win, and chess can be a Coin match.
-- Safe to run more than once.
begin;

-- ------------------------------------------------------------------ 1. a post in a story
alter table public.stories add column if not exists post_id bigint references public.posts (id) on delete cascade;
create index if not exists stories_post_idx on public.stories (post_id) where post_id is not null;

-- Only what anyone may see: the story's picture shows the post to people the author never chose.
create or replace function public.can_put_in_story(p_post bigint)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.posts p join public.profiles a on a.id = p.author_id
    where p.id = p_post and p.audience = 'public' and p.community_id is null
      and public.can_see_post(p.id) and not public.blocked_either(public.me(), p.author_id)
      and (public.owns(p.author_id) or not a.is_private));
$$;
revoke all on function public.can_put_in_story(bigint) from public, anon;
grant execute on function public.can_put_in_story(bigint) to authenticated;

create or replace function public.story_post_guard()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  if not public.can_put_in_story(new.post_id) then raise exception 'post_not_for_story' using hint = 'Only posts everyone can see can go in a story.'; end if;
  return new;
end;
$$;
revoke all on function public.story_post_guard() from public, anon, authenticated;
drop trigger if exists stories_post_guard on public.stories;
create trigger stories_post_guard before insert on public.stories for each row when (new.post_id is not null) execute function public.story_post_guard();

-- ------------------------------------------------------------------ 2. the rules of chess
-- A board is 64 letters, square 0 = a8 ... 63 = h1 (as in ChessEngine.kt); arrays start at 1, so square s is b[s + 1].
create or replace function porch_private.chess_board(p_fen text)
returns text[] language sql immutable set search_path = '' as $$
  select string_to_array(replace(replace(replace(replace(replace(replace(replace(replace(replace(split_part(p_fen, ' ', 1), '/', ''),
    '8', '........'), '7', '.......'), '6', '......'), '5', '.....'), '4', '....'), '3', '...'), '2', '..'), '1', '.'), null);
$$;

-- Can the side p_white take on square p_sq?
create or replace function porch_private.chess_hit(b text[], p_sq int, p_white boolean)
returns boolean language plpgsql immutable set search_path = '' as $$
declare r int := p_sq / 8; f int := p_sq % 8; rr int; ff int; i int; c text; far text;
  dr int[] := array[-1, 1, 0, 0, -1, -1, 1, 1]; df int[] := array[0, 0, -1, 1, -1, 1, -1, 1];
  nr int[] := array[-2, -2, -1, -1, 1, 1, 2, 2]; nf int[] := array[-1, 1, -2, 2, -2, 2, -1, 1];
  v_pawn text := case when p_white then 'P' else 'p' end; v_knight text := case when p_white then 'N' else 'n' end;
  v_king text := case when p_white then 'K' else 'k' end; v_queen text := case when p_white then 'Q' else 'q' end;
begin
  rr := case when p_white then r + 1 else r - 1 end;
  if rr between 0 and 7 and ((f > 0 and b[rr * 8 + f] = v_pawn) or (f < 7 and b[rr * 8 + f + 2] = v_pawn)) then return true; end if;
  for i in 1..8 loop
    rr := r + nr[i]; ff := f + nf[i];
    if rr between 0 and 7 and ff between 0 and 7 and b[rr * 8 + ff + 1] = v_knight then return true; end if;
    far := case when i <= 4 then (case when p_white then 'R' else 'r' end) else (case when p_white then 'B' else 'b' end) end;
    rr := r + dr[i]; ff := f + df[i];
    if rr between 0 and 7 and ff between 0 and 7 and b[rr * 8 + ff + 1] = v_king then return true; end if;
    while rr between 0 and 7 and ff between 0 and 7 loop
      c := b[rr * 8 + ff + 1];
      if c <> '.' then
        if c = far or c = v_queen then return true; end if;
        exit;
      end if;
      rr := rr + dr[i]; ff := ff + df[i];
    end loop;
  end loop;
  return false;
end;
$$;

-- The board after a move (not checked here).
create or replace function porch_private.chess_after(b text[], p_white boolean, p_ep int, p_from int, p_to int, p_promo text)
returns text[] language plpgsql immutable set search_path = '' as $$
declare c text := b[p_from + 1];
begin
  b[p_to + 1] := coalesce(case when p_white then upper(p_promo) else lower(p_promo) end, c);
  b[p_from + 1] := '.';
  if lower(c) = 'p' and p_to = p_ep then b[p_to + (case when p_white then 8 else -8 end) + 1] := '.'; end if;   -- en passant
  if lower(c) = 'k' and p_to - p_from = 2 then b[p_to] := b[p_to + 2]; b[p_to + 2] := '.'; end if;                -- castling: the rook too
  if lower(c) = 'k' and p_to - p_from = -2 then b[p_to + 2] := b[p_to - 1]; b[p_to - 1] := '.'; end if;
  return b;
end;
$$;

create or replace function porch_private.chess_square(p int) returns text language sql immutable set search_path = '' as $$ select chr(97 + p % 8) || (8 - p / 8)::text $$;
create or replace function porch_private.chess_index(p text) returns int language sql immutable set search_path = '' as $$
  select case when p ~ '^[a-h][1-8]$' then (8 - substr(p, 2, 1)::int) * 8 + ascii(p) - 97 else -1 end $$;

-- Every allowed move, like "e2e4" or "e7e8q". With p_uci only that one, with p_any just the first found.
create or replace function porch_private.chess_moves(p_fen text, p_uci text default null, p_any boolean default false)
returns setof text language plpgsql immutable set search_path = '' as $$
declare
  b text[] := porch_private.chess_board(p_fen); w boolean := split_part(p_fen, ' ', 2) = 'w'; v_rights text := split_part(p_fen, ' ', 3);
  v_ep int := porch_private.chess_index(split_part(p_fen, ' ', 4)); v_king int; v_home int := case when split_part(p_fen, ' ', 2) = 'w' then 60 else 4 end;
  s int; r int; f int; rr int; ff int; i int; c text; k text; t text; d int; v_to int; v_tos int[]; v_after text[]; v_name text; v_promo text; v_rook text;
  dr int[] := array[-1, 1, 0, 0, -1, -1, 1, 1]; df int[] := array[0, 0, -1, 1, -1, 1, -1, 1];
  nr int[] := array[-2, -2, -1, -1, 1, 1, 2, 2]; nf int[] := array[-1, 1, -2, 2, -2, 2, -1, 1];
  v_only int := case when p_uci is null then -1 else porch_private.chess_index(left(p_uci, 2)) end;
begin
  for s in 0..63 loop
    if v_only >= 0 and s <> v_only then continue; end if;
    c := b[s + 1];
    if c = '.' or (c = upper(c)) <> w then continue; end if;
    k := lower(c); r := s / 8; f := s % 8; v_tos := '{}';
    if k = 'p' then
      d := case when w then -1 else 1 end;
      if r + d between 0 and 7 then
        if b[(r + d) * 8 + f + 1] = '.' then
          v_tos := v_tos || ((r + d) * 8 + f);
          if r = (case when w then 6 else 1 end) and b[(r + 2 * d) * 8 + f + 1] = '.' then v_tos := v_tos || ((r + 2 * d) * 8 + f); end if;
        end if;
        foreach i in array array[-1, 1] loop
          if f + i between 0 and 7 then
            v_to := (r + d) * 8 + f + i; t := b[v_to + 1];
            if (t <> '.' and (t = upper(t)) <> w) or v_to = v_ep then v_tos := v_tos || v_to; end if;
          end if;
        end loop;
      end if;
    elsif k in ('n', 'k') then
      for i in 1..8 loop
        rr := r + (case when k = 'n' then nr[i] else dr[i] end); ff := f + (case when k = 'n' then nf[i] else df[i] end);
        if rr between 0 and 7 and ff between 0 and 7 then
          t := b[rr * 8 + ff + 1];
          if t = '.' or (t = upper(t)) <> w then v_tos := v_tos || (rr * 8 + ff); end if;
        end if;
      end loop;
      if k = 'k' and s = v_home and not porch_private.chess_hit(b, s, not w) then
        v_rook := case when w then 'R' else 'r' end;
        if strpos(v_rights, case when w then 'K' else 'k' end) > 0 and b[s + 2] = '.' and b[s + 3] = '.' and b[s + 4] = v_rook
           and not porch_private.chess_hit(b, s + 1, not w) then v_tos := v_tos || (s + 2); end if;
        if strpos(v_rights, case when w then 'Q' else 'q' end) > 0 and b[s] = '.' and b[s - 1] = '.' and b[s - 2] = '.' and b[s - 3] = v_rook
           and not porch_private.chess_hit(b, s - 1, not w) then v_tos := v_tos || (s - 2); end if;
      end if;
    else
      for i in (case when k = 'b' then 5 else 1 end)..(case when k = 'r' then 4 else 8 end) loop
        rr := r + dr[i]; ff := f + df[i];
        while rr between 0 and 7 and ff between 0 and 7 loop
          t := b[rr * 8 + ff + 1];
          if t <> '.' and (t = upper(t)) = w then exit; end if;
          v_tos := v_tos || (rr * 8 + ff);
          if t <> '.' then exit; end if;
          rr := rr + dr[i]; ff := ff + df[i];
        end loop;
      end loop;
    end if;
    foreach v_to in array v_tos loop
      v_name := porch_private.chess_square(s) || porch_private.chess_square(v_to);
      if p_uci is not null and left(p_uci, 4) <> v_name then continue; end if;
      -- your own king may not stand in check afterwards
      v_after := porch_private.chess_after(b, w, v_ep, s, v_to, null);
      v_king := array_position(v_after, case when w then 'K' else 'k' end) - 1;
      if v_king is null or porch_private.chess_hit(v_after, v_king, not w) then continue; end if;
      if k = 'p' and v_to / 8 in (0, 7) then
        foreach v_promo in array array['q', 'r', 'b', 'n'] loop
          if p_uci is null or p_uci = v_name || v_promo then return next v_name || v_promo; end if;
        end loop;
      elsif p_uci is null or p_uci = v_name then return next v_name;
      end if;
      if p_any then return; end if;
    end loop;
  end loop;
end;
$$;

-- The position after an allowed move.
create or replace function porch_private.chess_play(p_fen text, p_uci text)
returns text language plpgsql immutable set search_path = '' as $$
declare
  b text[] := porch_private.chess_board(p_fen); w boolean := split_part(p_fen, ' ', 2) = 'w'; v_rights text := replace(split_part(p_fen, ' ', 3), '-', '');
  v_from int := porch_private.chess_index(left(p_uci, 2)); v_to int := porch_private.chess_index(substr(p_uci, 3, 2));
  c text := b[v_from + 1]; v_took boolean := b[v_to + 1] <> '.'; v_next text := '-'; v_rows text := ''; i int;
begin
  b := porch_private.chess_after(b, w, porch_private.chess_index(split_part(p_fen, ' ', 4)), v_from, v_to, nullif(substr(p_uci, 5, 1), ''));
  if lower(c) = 'p' and abs(v_to - v_from) = 16 then v_next := porch_private.chess_square((v_from + v_to) / 2); end if;
  if c = 'K' then v_rights := translate(v_rights, 'KQ', ''); elsif c = 'k' then v_rights := translate(v_rights, 'kq', ''); end if;
  if 63 in (v_from, v_to) then v_rights := replace(v_rights, 'K', ''); end if;
  if 56 in (v_from, v_to) then v_rights := replace(v_rights, 'Q', ''); end if;
  if 7 in (v_from, v_to) then v_rights := replace(v_rights, 'k', ''); end if;
  if 0 in (v_from, v_to) then v_rights := replace(v_rights, 'q', ''); end if;
  for i in 0..7 loop v_rows := v_rows || case when i > 0 then '/' else '' end || array_to_string(b[i * 8 + 1 : i * 8 + 8], ''); end loop;
  for i in reverse 8..1 loop v_rows := replace(v_rows, repeat('.', i), i::text); end loop;
  return v_rows || case when w then ' b ' else ' w ' end || coalesce(nullif(v_rights, ''), '-') || ' ' || v_next || ' '
    || case when lower(c) = 'p' or v_took then 0 else coalesce(nullif(split_part(p_fen, ' ', 5), '')::int, 0) + 1 end || ' '
    || coalesce(nullif(split_part(p_fen, ' ', 6), '')::int, 1) + (not w)::int;
end;
$$;

-- "checkmate", "stalemate", "draw" (50 moves, or too few pieces to win), or null while the game goes on.
create or replace function porch_private.chess_result(p_fen text)
returns text language plpgsql immutable set search_path = '' as $$
declare b text[] := porch_private.chess_board(p_fen); w boolean := split_part(p_fen, ' ', 2) = 'w'; v_left text;
begin
  if not exists (select 1 from porch_private.chess_moves(p_fen, null, true)) then
    return case when porch_private.chess_hit(b, array_position(b, case when w then 'K' else 'k' end) - 1, not w) then 'checkmate' else 'stalemate' end;
  end if;
  v_left := translate(lower(array_to_string(b, '')), '.k', '');
  if split_part(p_fen, ' ', 5)::int >= 100 or v_left in ('', 'b', 'n') then return 'draw'; end if;
  return null;
end;
$$;
revoke all on function porch_private.chess_board(text), porch_private.chess_hit(text[], int, boolean), porch_private.chess_after(text[], boolean, int, int, int, text),
  porch_private.chess_square(int), porch_private.chess_index(text), porch_private.chess_moves(text, text, boolean), porch_private.chess_play(text, text),
  porch_private.chess_result(text) from public, anon, authenticated;

-- As in 074, but the database decides. p_fen and p_result are still accepted, because installed apps send them, and ignored.
create or replace function public.game_chess_move(p_match uuid, p_uci text, p_fen text, p_result text default null)
returns public.game_matches language plpgsql security definer set search_path = public as $$
declare g public.game_matches; v_fen text; v_result text;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.kind <> 'chess' then raise exception 'bad_move'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if not public.owns(case g.turn when 'x' then g.x_id else g.o_id end) then raise exception 'not_your_turn'; end if;
  if p_uci is null or p_uci !~ '^[a-h][1-8][a-h][1-8][qrbn]?$'
     or not exists (select 1 from porch_private.chess_moves(g.board, p_uci, true)) then raise exception 'bad_move'; end if;
  v_fen := porch_private.chess_play(g.board, p_uci);
  v_result := porch_private.chess_result(v_fen);
  update public.game_matches set
    board = v_fen, history = ltrim(history || ' ' || p_uci), moves = g.moves + 1, last_cell = porch_private.chess_index(substr(p_uci, 3, 2)), updated_at = now(),
    turn = case g.turn when 'x' then 'o' else 'x' end,
    status = case v_result when 'checkmate' then 'won' when 'stalemate' then 'draw' when 'draw' then 'draw' else 'playing' end,
    winner = case when v_result = 'checkmate' then case g.turn when 'x' then g.x_id else g.o_id end end
  where id = p_match returning * into g;
  return g;
end;
$$;
revoke execute on function public.game_chess_move(uuid, text, text, text) from public, anon;
grant execute on function public.game_chess_move(uuid, text, text, text) to authenticated;

-- 142 and 145, now with chess too.
create or replace function public.coin_match(p_game uuid, p_amount int default null, p_yes boolean default null)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_other uuid; g record; v_ludo boolean := false; p uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select id, kind, x_id as a, o_id as b, moves, status, quick, 2 as many, coins, coins_state, coins_by into g
    from public.game_matches where id = p_game for update;
  if not found then
    v_ludo := true;
    select id, 'ludo'::text as kind, players[1] as a, players[2] as b, moves + (last_roll is not null)::int as moves, status,
           quick, cardinality(players) as many, coins, coins_state, coins_by into g
      from public.ludo_games where id = p_game for update;
  end if;
  if g.id is null or v_me not in (g.a, g.b) then raise exception 'not_allowed'; end if;
  v_other := case when g.a = v_me then g.b else g.a end;
  if g.many <> 2 then raise exception 'coin_match_no' using hint = 'A Coin match is not possible in this game.'; end if;
  if g.status <> 'playing' or g.moves > 0 or g.coins_state = 'on' then raise exception 'coin_match_late' using hint = 'The game has already started.'; end if;

  if p_yes is null then
    if p_amount = 0 and g.coins_by = v_me then
      if v_ludo then update public.ludo_games set coins = 0, coins_state = null, coins_by = null where id = p_game;
      else update public.game_matches set coins = 0, coins_state = null, coins_by = null where id = p_game; end if;
      return;
    end if;
    if p_amount is null or p_amount < 1 or p_amount > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  elsif not p_yes then
    if g.coins_state = 'asked' then
      if v_ludo then update public.ludo_games set coins = 0, coins_state = null, coins_by = null where id = p_game;
      else update public.game_matches set coins = 0, coins_state = null, coins_by = null where id = p_game; end if;
    end if;
    return;
  else
    -- the amount you say yes to must be the one you saw
    if g.coins_state is distinct from 'asked' or g.coins_by = v_me or p_amount is distinct from g.coins then
      raise exception 'coin_match_changed' using hint = 'The question changed. Look again.';
    end if;
    if g.coins > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  end if;

  if not (g.quick or public.are_friends(v_me, v_other)) or public.blocked_either(v_me, v_other)
     or exists (select 1 from public.profile_owners x where x.profile_id = v_other and x.owner_id = auth.uid()) then
    raise exception 'coin_match_no' using hint = 'A Coin match is not possible in this game.';
  end if;
  if porch_private.coin_matches_left(v_me) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;

  if p_yes is null then
    if coalesce((select balance from public.coin_balances where profile_id = v_me), 0) < p_amount then raise exception 'not_enough_coins'; end if;
    if v_ludo then update public.ludo_games set coins = p_amount, coins_state = 'asked', coins_by = v_me where id = p_game;
    else update public.game_matches set coins = p_amount, coins_state = 'asked', coins_by = v_me where id = p_game; end if;
    return;
  end if;
  if porch_private.coin_matches_left(v_other) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;
  -- both rows locked in the same order as send_coins, so nothing gets stuck
  insert into public.coin_balances (profile_id) select x from unnest(array[v_me, v_other]) x order by x on conflict do nothing;
  perform 1 from public.coin_balances where profile_id in (v_me, v_other) order by profile_id for update;
  foreach p in array array[v_me, v_other] loop
    perform porch_private.coin_move(p, -g.coins, 'match_in', case when p = v_me then v_other else v_me end, '', null);
  end loop;
  if v_ludo then update public.ludo_games set coins_state = 'on' where id = p_game;
  else update public.game_matches set coins_state = 'on' where id = p_game; end if;
end;
$$;
revoke all on function public.coin_match(uuid, int, boolean) from public, anon;
grant execute on function public.coin_match(uuid, int, boolean) to authenticated;

create or replace function porch_private.game_look(p_kind text, p_new boolean, p_coins int)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_row public.game_queue; v_other uuid; v_first uuid; v_second uuid; v_id uuid; v_coins int := 0; p uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind is null or p_kind not in ('tictactoe', 'four', 'chess', 'ludo') then raise exception 'bad_game'; end if;
  if p_coins < 0 or p_coins > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  -- one search at a time per game, so two people can't both take the same third one
  perform pg_advisory_xact_lock(hashtext('game_find:' || p_kind));
  select * into v_row from public.game_queue where profile_id = v_me for update;
  if v_row.match_id is not null and v_row.kind = p_kind and (v_row.coins > 0) = (p_coins > 0) and not p_new then return v_row.match_id; end if;
  if (select count(*) from public.game_matches where quick and status = 'playing' and v_me in (x_id, o_id))
     + (select count(*) from public.ludo_games where quick and status = 'playing' and players @> array[v_me] and not (v_me = any (out_players))) >= 5 then
    raise exception 'too_many_games' using hint = 'Finish one of your quick matches first (at most 5 at a time).';
  end if;
  if p_coins > 0 then
    if porch_private.coin_matches_left(v_me) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;
    if coalesce((select balance from public.coin_balances where profile_id = v_me), 0) < p_coins then raise exception 'not_enough_coins'; end if;
  end if;
  delete from public.game_queue where seen_at < now() - interval '1 hour';

  select q.profile_id, least(q.coins, p_coins) into v_other, v_coins from public.game_queue q
   where q.kind = p_kind and q.match_id is null and q.profile_id <> v_me
     and q.seen_at > now() - interval '12 seconds'
     and not public.blocked_either(v_me, q.profile_id)
     and not exists (select 1 from public.profile_owners a where a.profile_id = q.profile_id and a.owner_id = auth.uid())
     and not exists (select 1 from public.profile_owners a join public.banned_accounts b on b.owner_id = a.owner_id
                      where a.profile_id = q.profile_id and (b.until is null or b.until > now()))
     -- someone looking for a Coin match only meets someone who is too, and who still has the coins
     and (q.coins > 0) = (p_coins > 0)
     and (p_coins = 0 or (porch_private.coin_matches_left(q.profile_id) > 0
          and coalesce((select b.balance from public.coin_balances b where b.profile_id = q.profile_id), 0) >= least(q.coins, p_coins)))
   order by least(q.coins, p_coins) desc, q.since limit 1 for update of q skip locked;

  if v_other is null then
    insert into public.game_queue (profile_id, kind, coins) values (v_me, p_kind, p_coins)
    on conflict (profile_id) do update set
      since = case when p_new or game_queue.kind <> excluded.kind or (game_queue.coins > 0) <> (excluded.coins > 0) or game_queue.match_id is not null
                        or game_queue.seen_at < now() - interval '12 seconds' then now() else game_queue.since end,
      kind = excluded.kind, coins = excluded.coins, seen_at = now(), match_id = null;
    return null;
  end if;

  -- who starts is luck
  if random() < 0.5 then v_first := v_me; v_second := v_other; else v_first := v_other; v_second := v_me; end if;
  if p_kind = 'ludo' then
    insert into public.ludo_games (players, seats, pieces, created_by, quick, coins, coins_state, coins_by)
    values (array[v_first, v_second], array[0, 2], array_fill(-1, array[8]), v_me, true,
            v_coins, case when v_coins > 0 then 'on' end, case when v_coins > 0 then v_me end) returning id into v_id;
  else
    insert into public.game_matches (kind, x_id, o_id, board, quick, coins, coins_state, coins_by)
    values (p_kind, v_first, v_second, case p_kind when 'tictactoe' then repeat('.', 9) when 'four' then repeat('.', 42)
                                         else 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1' end, true,
            v_coins, case when v_coins > 0 then 'on' end, case when v_coins > 0 then v_me end) returning id into v_id;
  end if;
  if v_coins > 0 then
    -- both already said how much they want to put in: the smaller of the two counts (rows locked in the same order as send_coins)
    perform 1 from public.coin_balances where profile_id in (v_me, v_other) order by profile_id for update;
    foreach p in array array[v_me, v_other] loop
      perform porch_private.coin_move(p, -v_coins, 'match_in', case when p = v_me then v_other else v_me end, '', null);
    end loop;
  end if;
  update public.game_queue set match_id = v_id where profile_id = v_other;
  insert into public.game_queue (profile_id, kind, coins, match_id) values (v_me, p_kind, p_coins, v_id)
  on conflict (profile_id) do update set kind = excluded.kind, coins = excluded.coins, match_id = excluded.match_id, seen_at = now();
  return v_id;
end;
$$;
revoke all on function porch_private.game_look(text, boolean, int) from public, anon, authenticated;

notify pgrst, 'reload schema';
commit;
