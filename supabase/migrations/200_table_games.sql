-- 200: Two new games with 2 to 4 friends: Snakes and ladders ('snakes') and Last card ('cards').
-- - The database rolls, shuffles and deals, and checks every move. Nobody can choose a number or see another's hand:
--   the hands and the pile to draw from are in porch_private.table_cards, which no app can read; table_look gives
--   each player only their own cards.
-- - Snakes and ladders: everyone starts beside the board (0). You need the exact number to reach 100. A 6 rolls again,
--   at most twice in a row.
-- - Last card: 108 cards, seven each. Match the colour or the sign, or play a card that fits everything. Say "Last card!"
--   when you play your last but one, or you draw two. Who has no cards left wins.
-- The same rules are in TableLogic.kt (for playing against the phone): change both together.
-- Safe to run more than once.
begin;

create table if not exists public.table_games (
  id          uuid primary key default gen_random_uuid(),
  kind        text not null check (kind in ('snakes', 'cards')),
  players     uuid[] not null,
  turn        int not null default 0,             -- index into players
  places      int[],                              -- snakes: 0 (beside the board) to 100
  sixes       int not null default 0,
  top         text,                               -- cards: the card on the table ...
  color       text,                               -- ... and the colour that counts
  dir         int not null default 1,
  counts      int[],                              -- how many cards each player has
  drew        boolean not null default false,     -- drew a card this turn: play that one or pass
  last        jsonb,                              -- what just happened, for the app to show: {by, what, ...}
  out_players uuid[] not null default '{}',
  status      text not null default 'playing' check (status in ('playing', 'won', 'cancelled')),
  winner      uuid,
  moves       int not null default 0,
  hidden_by   uuid[] not null default '{}',
  created_by  uuid not null,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  check (cardinality(players) between 2 and 4)
);
create index if not exists table_games_players on public.table_games using gin (players);
alter table public.table_games enable row level security;
drop policy if exists "players see their table games" on public.table_games;
create policy "players see their table games" on public.table_games for select to authenticated
  using (players && array(select public.my_profile_ids()));
revoke all on public.table_games from anon, authenticated;
grant select on public.table_games to authenticated;

create table if not exists porch_private.table_cards (
  game_id uuid primary key references public.table_games(id) on delete cascade,
  hands   jsonb not null,                         -- one array of cards per player
  deck    text[] not null,                        -- the next card is the first
  pile    text[] not null default '{}',           -- played before the top one: shuffled again when the deck is empty
  drawn   text
);
alter table porch_private.table_cards enable row level security;
revoke all on porch_private.table_cards from public, anon, authenticated;

-- Where a ladder's foot or a snake's head leads, else the square itself.
create or replace function porch_private.snakes_to(p int) returns int language sql immutable set search_path = '' as $$
  select coalesce((jsonb_build_object(
    '4', 25, '9', 31, '20', 42, '28', 76, '40', 59, '51', 67, '63', 81, '71', 91,
    '27', 6, '36', 14, '48', 30, '57', 38, '69', 33, '88', 54, '94', 72, '98', 65) ->> p::text)::int, p);
$$;
revoke execute on function porch_private.snakes_to(int) from public, anon, authenticated;

-- Does this card go on the one on the table?  r5, yS (wait), gR (turn round), bD (draw two), w (any colour), wF (any colour, draw four)
create or replace function porch_private.card_fits(p_card text, p_top text, p_color text) returns boolean language sql immutable set search_path = '' as $$
  select left(p_card, 1) = 'w' or left(p_card, 1) = p_color or (left(p_top, 1) <> 'w' and substr(p_card, 2) = substr(p_top, 2));
$$;
revoke execute on function porch_private.card_fits(text, text, text) from public, anon, authenticated;

-- The next player still in the game, p_steps further in the way play goes.
create or replace function porch_private.table_next(g public.table_games, p_from int, p_steps int default 1) returns int language plpgsql immutable set search_path = '' as $$
declare n int := cardinality(g.players); i int := p_from; s int := p_steps;
begin
  while s > 0 loop
    for k in 1 .. n loop
      i := ((i + g.dir) % n + n) % n;
      exit when not (g.players[i + 1] = any (g.out_players));
    end loop;
    s := s - 1;
  end loop;
  return i;
end;
$$;
revoke execute on function porch_private.table_next(public.table_games, int, int) from public, anon, authenticated;

-- Give a player cards from the deck; an empty deck is made of the played cards again. Returns what was drawn.
create or replace function porch_private.table_draw(p_game uuid, p_player int, p_n int) returns text[] language plpgsql security definer set search_path = '' as $$
declare c porch_private.table_cards; v_got text[] := '{}'; v_hand jsonb;
begin
  select * into c from porch_private.table_cards where game_id = p_game for update;
  for k in 1 .. p_n loop
    if cardinality(c.deck) = 0 then
      c.deck := coalesce((select array_agg(x order by random()) from unnest(c.pile) x), '{}'); c.pile := '{}';
    end if;
    exit when cardinality(c.deck) = 0;
    v_got := v_got || c.deck[1]; c.deck := c.deck[2:];
  end loop;
  v_hand := (c.hands -> p_player) || to_jsonb(v_got);
  update porch_private.table_cards set deck = c.deck, pile = c.pile, hands = jsonb_set(hands, array[p_player::text], v_hand) where game_id = p_game;
  update public.table_games set counts[p_player + 1] = jsonb_array_length(v_hand) where id = p_game;
  return v_got;
end;
$$;
revoke execute on function porch_private.table_draw(uuid, int, int) from public, anon, authenticated;

-- The game as one player sees it: everything on the table, and only their own cards.
create or replace function public.table_look(p_game uuid) returns jsonb language plpgsql stable security definer set search_path = public as $$
declare g public.table_games; v_i int; c porch_private.table_cards;
begin
  select * into g from public.table_games where id = p_game;
  select i - 1 into v_i from unnest(g.players) with ordinality as p(id, i) where public.owns(p.id) order by p.id = public.me() desc limit 1;
  if g.id is null or v_i is null then raise exception 'not_allowed'; end if;
  if g.kind <> 'cards' then return to_jsonb(g); end if;
  select * into c from porch_private.table_cards where game_id = p_game;
  return to_jsonb(g) || jsonb_build_object('hand', coalesce(c.hands -> v_i, '[]'::jsonb), 'drawn', case when g.turn = v_i and g.drew then c.drawn end, 'left', coalesce(cardinality(c.deck), 0));
end;
$$;
revoke execute on function public.table_look(uuid) from public, anon;
grant execute on function public.table_look(uuid) to authenticated;

create or replace function public.table_start(p_kind text, p_friends uuid[]) returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_id uuid; v_chat uuid; f uuid; v_players uuid[]; n int; v_deck text[]; v_hands jsonb := '[]'; v_first int;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select array_agg(distinct x) into p_friends from unnest(p_friends) x where x is not null and x <> v_me;
  if p_kind is null or p_kind not in ('snakes', 'cards') or coalesce(cardinality(p_friends), 0) not between 1 and 3 then
    raise exception 'bad_game' using hint = 'Pick 1 to 3 friends.';
  end if;
  foreach f in array p_friends loop
    if not public.are_friends(v_me, f) or public.blocked_either(v_me, f) then
      raise exception 'friends_only' using hint = 'You can play with your friends.';
    end if;
  end loop;
  if (select count(*) from public.table_games where status = 'playing' and players @> array[v_me] and not (v_me = any (out_players))) >= 10 then
    raise exception 'too_many_games' using hint = 'Finish a game first (at most 10 at a time).';
  end if;
  v_players := v_me || p_friends; n := cardinality(v_players);
  if p_kind = 'snakes' then
    insert into public.table_games (kind, players, places, created_by) values ('snakes', v_players, array_fill(0, array[n]), v_me) returning id into v_id;
  else
    select array_agg(x order by random()) into v_deck from (
      select c || v from unnest(array['r', 'y', 'g', 'b']) c, unnest(array['0', '1', '1', '2', '2', '3', '3', '4', '4', '5', '5', '6', '6', '7', '7', '8', '8', '9', '9', 'S', 'S', 'R', 'R', 'D', 'D']) v
      union all select unnest(array['w', 'w', 'w', 'w', 'wF', 'wF', 'wF', 'wF'])) d(x);
    for i in 0 .. n - 1 loop v_hands := v_hands || jsonb_build_array(to_jsonb(v_deck[i * 7 + 1 : i * 7 + 7])); end loop;
    v_deck := v_deck[n * 7 + 1 :];
    -- the first card on the table is always a number
    select i into v_first from unnest(v_deck) with ordinality d(x, i) where x ~ '^[rygb][0-9]$' order by i limit 1;
    insert into public.table_games (kind, players, top, color, counts, created_by)
    values ('cards', v_players, v_deck[v_first], left(v_deck[v_first], 1), array_fill(7, array[n]), v_me) returning id into v_id;
    insert into porch_private.table_cards (game_id, hands, deck) values (v_id, v_hands, v_deck[: v_first - 1] || v_deck[v_first + 1 :]);
  end if;
  foreach f in array p_friends loop
    begin
      v_chat := public.start_direct_chat(f);
      insert into public.messages (chat_id, sender_id, body)
      values (v_chat, v_me, '🎮 Let''s play ' || case p_kind when 'snakes' then 'Snakes and ladders' else 'Last card' end || '! [game:' || v_id || ']');
    exception when others then null;    -- the game still starts if a message can't be sent
    end;
  end loop;
  return v_id;
end;
$$;
revoke execute on function public.table_start(text, uuid[]) from public, anon;
grant execute on function public.table_start(text, uuid[]) to authenticated;

-- The game, locked, when it is your turn in it.
create or replace function porch_private.table_mine(p_game uuid, p_kind text) returns public.table_games language plpgsql security definer set search_path = public as $$
declare g public.table_games;
begin
  select * into g from public.table_games where id = p_game for update;
  if g.id is null or g.kind <> p_kind or public.is_banned() or not exists (select 1 from unnest(g.players) p where public.owns(p)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if not public.owns(g.players[g.turn + 1]) then raise exception 'not_your_turn'; end if;
  return g;
end;
$$;
revoke execute on function porch_private.table_mine(uuid, text) from public, anon, authenticated;

create or replace function public.snakes_roll(p_game uuid) returns jsonb language plpgsql security definer set search_path = public as $$
declare g public.table_games := porch_private.table_mine(p_game, 'snakes'); v_d int := 1 + floor(random() * 6)::int; v_from int; v_step int; v_to int; v_again boolean;
begin
  v_from := g.places[g.turn + 1];
  v_step := case when v_from + v_d > 100 then v_from else v_from + v_d end;     -- the exact number is needed at the end
  v_to := porch_private.snakes_to(v_step);
  v_again := v_d = 6 and g.sixes < 2 and v_to < 100;
  g.places[g.turn + 1] := v_to;
  update public.table_games set places = g.places, moves = g.moves + 1, updated_at = now(),
    last = jsonb_build_object('by', g.turn, 'what', 'roll', 'n', v_d, 'from', v_from, 'step', v_step, 'to', v_to),
    status = case when v_to = 100 then 'won' else 'playing' end, winner = case when v_to = 100 then g.players[g.turn + 1] end,
    sixes = case when v_again then g.sixes + 1 else 0 end,
    turn = case when v_again or v_to = 100 then g.turn else porch_private.table_next(g, g.turn) end
  where id = p_game;
  return public.table_look(p_game);
end;
$$;
revoke execute on function public.snakes_roll(uuid) from public, anon;
grant execute on function public.snakes_roll(uuid) to authenticated;

-- Play one of your cards. p_color: the colour you choose with a card that fits everything. p_said: you said "Last card!".
create or replace function public.cards_play(p_game uuid, p_card text, p_color text default null, p_said boolean default false) returns jsonb
language plpgsql security definer set search_path = public as $$
declare g public.table_games := porch_private.table_mine(p_game, 'cards'); c porch_private.table_cards; v_hand jsonb; v_at int; v_sign text; v_next int; v_take int; v_forgot boolean := false; v_after int;
begin
  select * into c from porch_private.table_cards where game_id = p_game for update;
  v_hand := c.hands -> g.turn;
  select i - 1 into v_at from jsonb_array_elements_text(v_hand) with ordinality h(x, i) where x = p_card limit 1;
  if v_at is null or not porch_private.card_fits(p_card, g.top, g.color) or (g.drew and p_card is distinct from c.drawn) then raise exception 'bad_move'; end if;
  if left(p_card, 1) = 'w' and coalesce(p_color, '') not in ('r', 'y', 'g', 'b') then raise exception 'pick_color' using hint = 'Choose a colour.'; end if;
  v_hand := v_hand - v_at; v_after := jsonb_array_length(v_hand); v_sign := substr(p_card, 2);
  update porch_private.table_cards set hands = jsonb_set(hands, array[g.turn::text], v_hand), pile = pile || g.top, drawn = null where game_id = p_game;
  g.top := p_card; g.color := case when left(p_card, 1) = 'w' then p_color else left(p_card, 1) end; g.counts[g.turn + 1] := v_after;
  if v_sign = 'R' then g.dir := -g.dir; end if;
  v_next := porch_private.table_next(g, g.turn);
  v_take := case when p_card = 'wF' then 4 when v_sign = 'D' then 2 else 0 end;
  update public.table_games set top = g.top, color = g.color, counts = g.counts, dir = g.dir, drew = false, moves = g.moves + 1, updated_at = now(),
    status = case when v_after = 0 then 'won' else 'playing' end, winner = case when v_after = 0 then g.players[g.turn + 1] end
  where id = p_game;
  if v_after > 0 then
    if v_after = 1 and not coalesce(p_said, false) then v_forgot := true; perform porch_private.table_draw(p_game, g.turn, 2); end if;
    if v_take > 0 then perform porch_private.table_draw(p_game, v_next, v_take); end if;
  end if;
  update public.table_games set
    last = jsonb_build_object('by', g.turn, 'what', 'play', 'card', p_card, 'color', g.color, 'forgot', v_forgot, 'said', v_after = 1 and not v_forgot)
      || case when v_take > 0 or v_sign = 'S' then jsonb_build_object('hit', v_next, 'take', v_take) else '{}' end,
    turn = case when v_after = 0 then g.turn
                when v_take > 0 or v_sign = 'S' then porch_private.table_next(g, v_next)
                -- between two, turning round gives you another turn
                when v_sign = 'R' and cardinality(g.players) - cardinality(g.out_players) = 2 then g.turn
                else v_next end
  where id = p_game;
  return public.table_look(p_game);
end;
$$;
revoke execute on function public.cards_play(uuid, text, text, boolean) from public, anon;
grant execute on function public.cards_play(uuid, text, text, boolean) to authenticated;

-- Draw one card. When it fits you may play it; otherwise the turn passes by itself.
create or replace function public.cards_draw(p_game uuid) returns jsonb language plpgsql security definer set search_path = public as $$
declare g public.table_games := porch_private.table_mine(p_game, 'cards'); v_got text; v_can boolean;
begin
  if g.drew then raise exception 'bad_move' using hint = 'You drew a card already.'; end if;
  v_got := (porch_private.table_draw(p_game, g.turn, 1))[1];
  v_can := v_got is not null and porch_private.card_fits(v_got, g.top, g.color);
  update porch_private.table_cards set drawn = case when v_can then v_got end where game_id = p_game;
  update public.table_games set drew = v_can, moves = g.moves + 1, updated_at = now(), last = jsonb_build_object('by', g.turn, 'what', 'draw'),
    turn = case when v_can then g.turn else porch_private.table_next(g, g.turn) end where id = p_game;
  return public.table_look(p_game) || jsonb_build_object('got', v_got);     -- the one who drew may see it
end;
$$;
revoke execute on function public.cards_draw(uuid) from public, anon;
grant execute on function public.cards_draw(uuid) to authenticated;

-- Keep the card you drew.
create or replace function public.cards_pass(p_game uuid) returns jsonb language plpgsql security definer set search_path = public as $$
declare g public.table_games := porch_private.table_mine(p_game, 'cards');
begin
  if not g.drew then raise exception 'bad_move' using hint = 'Draw a card first.'; end if;
  update porch_private.table_cards set drawn = null where game_id = p_game;
  update public.table_games set drew = false, updated_at = now(), last = jsonb_build_object('by', g.turn, 'what', 'pass'), turn = porch_private.table_next(g, g.turn) where id = p_game;
  return public.table_look(p_game);
end;
$$;
revoke execute on function public.cards_pass(uuid) from public, anon;
grant execute on function public.cards_pass(uuid) to authenticated;

-- Leave. Before the first move the game is cancelled; later you're out, and the last one left wins.
create or replace function public.table_leave(p_game uuid) returns void language plpgsql security definer set search_path = public as $$
declare g public.table_games; v_me uuid; v_left uuid[]; v_i int; v_mine boolean;
begin
  select * into g from public.table_games where id = p_game for update;
  select p.id, p.i - 1 into v_me, v_i from unnest(g.players) with ordinality as p(id, i) where public.owns(p.id) order by p.id = public.me() desc limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' or v_me = any (g.out_players) then return; end if;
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
$$;
revoke execute on function public.table_leave(uuid) from public, anon;
grant execute on function public.table_leave(uuid) to authenticated;

-- Someone who hasn't played for 12 hours can be skipped, so a game never gets stuck.
create or replace function public.table_skip(p_game uuid) returns jsonb language plpgsql security definer set search_path = public as $$
declare g public.table_games;
begin
  select * into g from public.table_games where id = p_game for update;
  if g.id is null or not exists (select 1 from unnest(g.players) p where public.owns(p) and not (p = any (g.out_players))) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then raise exception 'game_over'; end if;
  if g.updated_at > now() - interval '12 hours' then raise exception 'too_soon' using hint = 'You can skip a player after 12 hours.'; end if;
  update porch_private.table_cards set drawn = null where game_id = p_game;
  update public.table_games set drew = false, sixes = 0, updated_at = now(), last = jsonb_build_object('by', g.turn, 'what', 'skipped'), turn = porch_private.table_next(g, g.turn) where id = p_game;
  return public.table_look(p_game);
end;
$$;
revoke execute on function public.table_skip(uuid) from public, anon;
grant execute on function public.table_skip(uuid) to authenticated;

create or replace function public.table_hide(p_game uuid) returns void language plpgsql security definer set search_path = public as $$
declare g public.table_games; v_me uuid;
begin
  select * into g from public.table_games where id = p_game for update;
  select p into v_me from unnest(g.players) p where public.owns(p) order by p = public.me() desc limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status = 'playing' and not (v_me = any (g.out_players)) then raise exception 'game_still_playing' using hint = 'Finish or leave the game first.'; end if;
  update public.table_games set hidden_by = array(select distinct unnest(hidden_by || v_me)) where id = p_game;
end;
$$;
revoke execute on function public.table_hide(uuid) from public, anon;
grant execute on function public.table_hide(uuid) to authenticated;

-- The new games count for the quest "play with friends" and the badge Game master too.
do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d from pg_proc p join pg_namespace n on n.oid = p.pronamespace where n.nspname = 'porch_private' and p.proname = 'quest_count' limit 1;
  if d is not null and d not like '%table_games%' then
    d := regexp_replace(d, '(select pl from public\.ludo_games g, unnest\(g\.players\) pl\s+where q\.goal = ''play'' and g\.players @> array\[p_me\] and g\.updated_at >= since and g\.status = ''won'')',
      E'\\1\n        union all\n        select pl from public.table_games g, unnest(g.players) pl\n         where q.goal = ''play'' and g.players @> array[p_me] and g.updated_at >= since and g.status = ''won''');
    if d not like '%table_games%' then raise exception 'quest_count looks different'; end if;
    execute d;
  end if;
  select pg_get_functiondef(p.oid) into d from pg_proc p where p.proname = 'give_automatic_badges' and pg_get_functiondef(p.oid) like '%ludo_games%' limit 1;
  if d is not null and d not like '%table_games%' then
    d := replace(d, 'from public.ludo_games g cross join unnest(g.players) u where g.winner is not null and u <> g.winner)',
      'from public.ludo_games g cross join unnest(g.players) u where g.winner is not null and u <> g.winner'
      || E'\n          union all select g.winner, u from public.table_games g cross join unnest(g.players) u where g.winner is not null and u <> g.winner)');
    if d not like '%table_games%' then raise exception 'give_automatic_badges looks different'; end if;
    execute d;
  end if;
end $do$;

notify pgrst, 'reload schema';
commit;
