-- 204: Coin match and "Find a player" for Snakes and ladders and Last card too (the owner's wish, 2 Jan 2027).
-- Between two, like the other games. What is special in Last card: you see your cards before the first move, so
-- - when both said yes to the coins, new cards are dealt;
-- - with coins in, the first player has started once they saw their cards (table_games.seen): going away then is losing.
--   The other one sees theirs after the first move.
-- Safe to run more than once.
begin;

alter table public.table_games add column if not exists quick boolean not null default false;
alter table public.table_games add column if not exists said jsonb;
alter table public.table_games add column if not exists coins int not null default 0;
alter table public.table_games add column if not exists coins_state text;
alter table public.table_games add column if not exists coins_by uuid;
alter table public.table_games add column if not exists seen boolean not null default false;
alter table public.game_queue drop constraint if exists game_queue_kind_check;
alter table public.game_queue add constraint game_queue_kind_check check (kind in ('tictactoe', 'four', 'chess', 'ludo', 'snakes', 'cards'));

-- Shuffle and deal a game of Last card (again): seven each, and the first card on the table is a number.
create or replace function porch_private.cards_deal(p_game uuid) returns void language plpgsql security definer set search_path = '' as $$
declare v_deck text[]; v_hands jsonb := '[]'; v_first int; n int;
begin
  select cardinality(players) into n from public.table_games where id = p_game and kind = 'cards' and moves = 0 and status = 'playing' for update;
  if n is null then raise exception 'bad_game'; end if;
  select array_agg(x order by random()) into v_deck from (
    select c || v from unnest(array['r', 'y', 'g', 'b']) c, unnest(array['0', '1', '1', '2', '2', '3', '3', '4', '4', '5', '5', '6', '6', '7', '7', '8', '8', '9', '9', 'S', 'S', 'R', 'R', 'D', 'D']) v
    union all select unnest(array['w', 'w', 'w', 'w', 'wF', 'wF', 'wF', 'wF'])) d(x);
  for i in 0 .. n - 1 loop v_hands := v_hands || jsonb_build_array(to_jsonb(v_deck[i * 7 + 1 : i * 7 + 7])); end loop;
  v_deck := v_deck[n * 7 + 1 :];
  select i into v_first from unnest(v_deck) with ordinality d(x, i) where x ~ '^[rygb][0-9]$' order by i limit 1;
  update public.table_games set top = v_deck[v_first], color = left(v_deck[v_first], 1), counts = array_fill(7, array[n]), drew = false, seen = false, updated_at = now() where id = p_game;
  insert into porch_private.table_cards (game_id, hands, deck) values (p_game, v_hands, v_deck[: v_first - 1] || v_deck[v_first + 1 :])
  on conflict (game_id) do update set hands = excluded.hands, deck = excluded.deck, pile = '{}', drawn = null;
end;
$$;

-- The coins of a game, wherever it is kept: each number is in one of the three tables only.
create or replace function porch_private.coin_match_set(p_game uuid, p_coins int, p_state text, p_by uuid) returns void language sql security definer set search_path = '' as $$
  update public.game_matches set coins = p_coins, coins_state = p_state, coins_by = p_by where id = p_game;
  update public.ludo_games set coins = p_coins, coins_state = p_state, coins_by = p_by where id = p_game;
  update public.table_games set coins = p_coins, coins_state = p_state, coins_by = p_by where id = p_game;
$$;
revoke execute on function porch_private.cards_deal(uuid), porch_private.coin_match_set(uuid, int, text, uuid) from public, anon, authenticated;

CREATE OR REPLACE FUNCTION public.coin_match(p_game uuid, p_amount integer DEFAULT NULL::integer, p_yes boolean DEFAULT NULL::boolean)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_me uuid := public.me(); v_other uuid; g record; p uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select id, kind, x_id as a, o_id as b, moves, status, quick, 2 as many, coins, coins_state, coins_by into g
    from public.game_matches where id = p_game for update;
  if not found then
    select id, 'ludo'::text as kind, players[1] as a, players[2] as b, moves + (last_roll is not null)::int as moves, status,
           quick, cardinality(players) as many, coins, coins_state, coins_by into g
      from public.ludo_games where id = p_game for update;
  end if;
  if not found then
    select id, kind, players[1] as a, players[2] as b, moves, status, quick, cardinality(players) as many, coins, coins_state, coins_by into g
      from public.table_games where id = p_game for update;
  end if;
  if g.id is null or v_me not in (g.a, g.b) then raise exception 'not_allowed'; end if;
  v_other := case when g.a = v_me then g.b else g.a end;
  if g.many <> 2 then raise exception 'coin_match_no' using hint = 'A Coin match is not possible in this game.'; end if;
  if g.status <> 'playing' or g.moves > 0 or g.coins_state = 'on' then raise exception 'coin_match_late' using hint = 'The game has already started.'; end if;

  if p_yes is null then
    if p_amount = 0 and g.coins_by = v_me then
      perform porch_private.coin_match_set(p_game, 0, null, null);
      return;
    end if;
    if p_amount is null or p_amount < 1 or p_amount > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  elsif not p_yes then
    if g.coins_state = 'asked' then
      perform porch_private.coin_match_set(p_game, 0, null, null);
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
    perform porch_private.coin_match_set(p_game, p_amount, 'asked', v_me);
    return;
  end if;
  if porch_private.coin_matches_left(v_other) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;
  -- both rows locked in the same order as send_coins, so nothing gets stuck
  insert into public.coin_balances (profile_id) select x from unnest(array[v_me, v_other]) x order by x on conflict do nothing;
  perform 1 from public.coin_balances where profile_id in (v_me, v_other) order by profile_id for update;
  foreach p in array array[v_me, v_other] loop
    perform porch_private.coin_move(p, -g.coins, 'match_in', case when p = v_me then v_other else v_me end, '', null);
  end loop;
  perform porch_private.coin_match_set(p_game, g.coins, 'on', g.coins_by);
  -- both have seen their cards by now: new ones, so nobody said yes because of a good hand
  if g.kind = 'cards' then perform porch_private.cards_deal(p_game); end if;
end;
$function$;

CREATE OR REPLACE FUNCTION porch_private.game_look(p_kind text, p_new boolean, p_coins integer)
 RETURNS uuid
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_me uuid := public.me(); v_row public.game_queue; v_other uuid; v_first uuid; v_second uuid; v_id uuid; v_coins int := 0; p uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind is null or p_kind not in ('tictactoe', 'four', 'chess', 'ludo', 'snakes', 'cards') then raise exception 'bad_game'; end if;
  if p_coins < 0 or p_coins > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  -- one search at a time per game, so two people can't both take the same third one
  perform pg_advisory_xact_lock(hashtext('game_find:' || p_kind));
  select * into v_row from public.game_queue where profile_id = v_me for update;
  if v_row.match_id is not null and v_row.kind = p_kind and (v_row.coins > 0) = (p_coins > 0) and not p_new then return v_row.match_id; end if;
  if (select count(*) from public.game_matches where quick and status = 'playing' and v_me in (x_id, o_id))
     + (select count(*) from public.ludo_games where quick and status = 'playing' and players @> array[v_me] and not (v_me = any (out_players)))
     + (select count(*) from public.table_games where quick and status = 'playing' and players @> array[v_me] and not (v_me = any (out_players))) >= 5 then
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
  elsif p_kind in ('snakes', 'cards') then
    insert into public.table_games (kind, players, places, created_by, quick, coins, coins_state, coins_by)
    values (p_kind, array[v_first, v_second], case when p_kind = 'snakes' then array[0, 0] end, v_me, true,
            v_coins, case when v_coins > 0 then 'on' end, case when v_coins > 0 then v_me end) returning id into v_id;
    if p_kind = 'cards' then perform porch_private.cards_deal(v_id); end if;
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
$function$;

CREATE OR REPLACE FUNCTION public.game_say(p_game uuid, p_say text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_me uuid; v_other uuid; v_said jsonb; v_new jsonb; v_where text := 'game';
begin
  if public.is_banned() then raise exception 'not_allowed'; end if;
  if p_say is null or p_say not in ('hi', 'good_luck', 'good_move', 'oops', 'haha', 'wow', 'your_turn', 'good_game', 'again') then
    raise exception 'bad_line';
  end if;
  select case when public.owns(x_id) then x_id when public.owns(o_id) then o_id end,
         case when public.owns(x_id) then o_id else x_id end, said
    into v_me, v_other, v_said from public.game_matches where id = p_game and quick for update;
  if not found then
    v_where := 'ludo';
    select (select p from unnest(players) p where public.owns(p) limit 1),
           (select p from unnest(players) p where not public.owns(p) limit 1), said
      into v_me, v_other, v_said from public.ludo_games where id = p_game and quick for update;
  end if;
  if not found then
    v_where := 'table';
    select (select p from unnest(players) p where public.owns(p) limit 1),
           (select p from unnest(players) p where not public.owns(p) limit 1), said
      into v_me, v_other, v_said from public.table_games where id = p_game and quick for update;
  end if;
  if v_me is null or public.blocked_either(v_me, v_other) then raise exception 'not_allowed'; end if;
  if v_said ->> 'by' = v_me::text and (v_said ->> 'at')::timestamptz > now() - interval '1.5 seconds' then
    raise exception 'slow_down' using hint = 'One at a time.';
  end if;
  v_new := jsonb_build_object('by', v_me, 'say', p_say, 'at', now());
  if v_where = 'ludo' then update public.ludo_games set said = v_new where id = p_game;
  elsif v_where = 'table' then update public.table_games set said = v_new where id = p_game;
  else update public.game_matches set said = v_new where id = p_game; end if;
end;
$function$;

CREATE OR REPLACE FUNCTION public.game_claim(p_game uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare g public.game_matches; l public.ludo_games; t public.table_games; v_me uuid; v_void boolean;
begin
  select * into g from public.game_matches where id = p_game and (quick or coins_state = 'on') for update;
  if g.id is not null then
    v_me := case when public.owns(g.x_id) then g.x_id when public.owns(g.o_id) then g.o_id end;
    if v_me is null then raise exception 'not_allowed'; end if;
    if g.status <> 'playing' then return; end if;
    if (case g.turn when 'x' then g.x_id else g.o_id end) = v_me or g.updated_at > now() - (case when g.quick and g.coins_state = 'on' then interval '5 minutes' when g.quick then interval '2 minutes' else interval '1 day' end) then
      raise exception 'too_early' using hint = 'They still have time to move.';
    end if;
    update public.game_matches set status = case when g.moves < 2 then 'cancelled' else 'resigned' end,
      winner = case when g.moves < 2 then null else v_me end, updated_at = now() where id = p_game;
    return;
  end if;
  select * into t from public.table_games where id = p_game and (quick or coins_state = 'on') for update;
  if t.id is not null then
    select p into v_me from unnest(t.players) p where public.owns(p) limit 1;
    if v_me is null then raise exception 'not_allowed'; end if;
    if t.status <> 'playing' then return; end if;
    if t.players[t.turn + 1] = v_me or t.updated_at > now() - (case when t.quick and t.coins_state = 'on' then interval '5 minutes' when t.quick then interval '2 minutes' else interval '1 day' end) then
      raise exception 'too_early' using hint = 'They still have time to move.';
    end if;
    -- with coins, someone who played or saw their cards was here: stopping then is losing
    v_void := t.moves < 2 and not (t.coins_state is not distinct from 'on' and ((t.last ->> 'by')::int is not distinct from t.turn or t.seen));
    update public.table_games set status = case when v_void then 'cancelled' else 'won' end, winner = case when v_void then null else v_me end,
      out_players = t.out_players || t.players[t.turn + 1], updated_at = now(), last = jsonb_build_object('by', t.turn, 'what', 'left') where id = p_game;
    return;
  end if;
  select * into l from public.ludo_games where id = p_game and (quick or coins_state = 'on') for update;
  select p into v_me from unnest(l.players) p where public.owns(p) limit 1;
  if l.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if l.status <> 'playing' then return; end if;
  if l.players[l.turn + 1] = v_me or l.updated_at > now() - (case when l.quick and l.coins_state = 'on' then interval '5 minutes' when l.quick then interval '2 minutes' else interval '1 day' end) then
    raise exception 'too_early' using hint = 'They still have time to move.';
  end if;
  -- with coins, someone who has rolled was here: stopping then is losing
  v_void := l.moves < 2 and not (l.coins_state is not distinct from 'on' and l.rolled & (1 << l.turn) <> 0);
  update public.ludo_games set status = case when v_void then 'cancelled' else 'won' end,
    winner = case when v_void then null else v_me end,
    out_players = l.out_players || l.players[l.turn + 1], updated_at = now() where id = p_game;
end;
$function$;

CREATE OR REPLACE FUNCTION porch_private.coin_match_over()
 RETURNS trigger
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare r record; v_a uuid; v_b uuid; v_winner uuid;
begin
  if tg_op = 'DELETE' then r := old; else r := new; end if;
  if tg_table_name in ('ludo_games', 'table_games') then v_a := r.players[1]; v_b := r.players[2]; else v_a := r.x_id; v_b := r.o_id; end if;
  if tg_op = 'UPDATE' then
    if new.coins_state = 'asked' and (new.status <> 'playing') then new.coins_state := null; new.coins := 0; end if;
    if new.coins_state is distinct from 'on' or new.status = 'playing' then return new; end if;
    v_winner := case when new.status in ('won', 'resigned') then new.winner end;
    new.coins_state := case when v_winner is null then 'back' else 'won' end;
    perform porch_private.coin_match_pay(v_a, v_b, new.coins, v_winner);
    return new;
  end if;
  if old.coins_state = 'on' then perform porch_private.coin_match_pay(v_a, v_b, old.coins, null); end if;
  return old;
end;
$function$;

CREATE OR REPLACE FUNCTION public.table_look(p_game uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare g public.table_games; v_i int; c porch_private.table_cards;
begin
  select * into g from public.table_games where id = p_game;
  select i - 1 into v_i from unnest(g.players) with ordinality as p(id, i) where public.owns(p.id) order by p.id = public.me() desc limit 1;
  if g.id is null or v_i is null then raise exception 'not_allowed'; end if;
  if g.kind <> 'cards' then return to_jsonb(g); end if;
  if g.coins_state = 'on' and g.status = 'playing' and g.moves = 0 then
    -- with coins in, seeing your cards is the start: the first player can't look and then take the coins back.
    -- The other one gets theirs with the first card played, so until then they can go away.
    if g.turn <> v_i then return to_jsonb(g) || jsonb_build_object('hand', '[]'::jsonb, 'drawn', null, 'left', 108 - 15); end if;
    if not g.seen and current_setting('transaction_read_only') = 'off' then update public.table_games set seen = true where id = p_game; end if;
    g.seen := true;
  end if;
  select * into c from porch_private.table_cards where game_id = p_game;
  return to_jsonb(g) || jsonb_build_object('hand', coalesce(c.hands -> v_i, '[]'::jsonb), 'drawn', case when g.turn = v_i and g.drew then c.drawn end, 'left', coalesce(cardinality(c.deck), 0));
end;
$function$;

CREATE OR REPLACE FUNCTION public.table_leave(p_game uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare g public.table_games; v_me uuid; v_left uuid[]; v_i int; v_mine boolean;
begin
  select * into g from public.table_games where id = p_game for update;
  select p.id, p.i - 1 into v_me, v_i from unnest(g.players) with ordinality as p(id, i) where public.owns(p.id) order by p.id = public.me() desc limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' or v_me = any (g.out_players) then return; end if;
  if g.moves = 0 and g.coins_state = 'on' and g.seen and g.turn = v_i and cardinality(g.players) = 2 then
    update public.table_games set status = 'won', winner = (select p from unnest(g.players) p where p <> v_me), out_players = g.out_players || v_me,
      updated_at = now(), last = jsonb_build_object('by', v_i, 'what', 'left') where id = p_game;
    return;
  end if;
  if g.moves = 0 then update public.table_games set status = 'cancelled', updated_at = now() where id = p_game; return; end if;
  v_mine := g.turn = v_i; g.out_players := g.out_players || v_me;
  v_left := array(select p from unnest(g.players) p where not (p = any (g.out_players)));
  if g.kind = 'cards' then
    -- their cards go back under the played ones
    update porch_private.table_cards set pile = pile || array(select jsonb_array_elements_text(hands -> v_i)), hands = jsonb_set(hands, array[v_i::text], '[]'),
      drawn = case when v_mine then null else drawn end where game_id = p_game;
    g.counts[v_i + 1] := 0;
  end if;
  update public.table_games set out_players = g.out_players, counts = g.counts, updated_at = now(), last = jsonb_build_object('by', v_i, 'what', 'left'),
    status = case when cardinality(v_left) = 1 then 'won' else 'playing' end, winner = case when cardinality(v_left) = 1 then v_left[1] end,
    sixes = case when v_mine then 0 else g.sixes end, drew = case when v_mine then false else g.drew end,
    turn = case when v_mine then porch_private.table_next(g, g.turn) else g.turn end
  where id = p_game;
end;
$function$;

drop trigger if exists coin_match_over on public.table_games;
create trigger coin_match_over before delete or update of status on public.table_games for each row execute function porch_private.coin_match_over();

-- replacing a function keeps who may call it; said again so it can't be wrong
revoke execute on function public.coin_match(uuid, int, boolean), public.game_say(uuid, text), public.game_claim(uuid), public.table_look(uuid), public.table_leave(uuid) from public, anon;
grant execute on function public.coin_match(uuid, int, boolean), public.game_say(uuid, text), public.game_claim(uuid), public.table_look(uuid), public.table_leave(uuid) to authenticated;
revoke execute on function porch_private.game_look(text, boolean, int), porch_private.coin_match_over() from public, anon, authenticated;

notify pgrst, 'reload schema';
commit;
