-- 200: Snakes and ladders and Last card: the database rolls, deals and checks; nobody sees another's cards.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') and blocked in (:'p_bob', :'p_alice', :'p_carol');
delete from public.friendships where :'p_bob' in (requester, addressee) and (:'p_alice' in (requester, addressee) or :'p_carol' in (requester, addressee));
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
create function pg_temp.hands(g uuid, h jsonb, t text, c text, k int) returns void language sql as $$
  update porch_private.table_cards set hands = h, drawn = null where game_id = g;
  update public.table_games set top = t, color = c, turn = k, drew = false, counts = (select array_agg(jsonb_array_length(x) order by i) from jsonb_array_elements(h) with ordinality e(x, i)) where id = g;
$$;

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.table_start('snakes', array[%L]::uuid[])$$, :'p_carol'), 'friends_only');
select test.expect_error(format($$select public.table_start('poker', array[%L]::uuid[])$$, :'p_alice'), 'bad_game');
select public.table_start('snakes', array[:'p_alice']::uuid[]) as s \gset
select public.table_start('cards', array[:'p_alice']::uuid[]) as c \gset
select test.ok((select count(*) = 2 from public.messages where body like '🎮 Let''s play %' and (body like '%' || :'s' || '%' or body like '%' || :'c' || '%')), 'the friend gets a message');
-- nobody else, and no way round the functions
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) = 0 from public.table_games where id in (:'s', :'c')), 'others cannot see the games');
select test.expect_error(format($$select public.table_look(%L)$$, :'c'), 'not_allowed');
select test.expect_error(format($$select public.snakes_roll(%L)$$, :'s'), 'not_allowed');
select test.expect_error(format($$select public.cards_draw(%L)$$, :'c'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.snakes_roll(%L)$$, :'s'), 'not_your_turn');
select test.expect_error(format($$update public.table_games set winner = %L where id = %L$$, :'p_alice', :'s'), 'permission denied');
select test.expect_error('select * from porch_private.table_cards', 'permission denied');
select test.ok((select jsonb_array_length(l -> 'hand') = 7 and not (l ? 'hands') and not (l ? 'deck') and l ->> 'top' ~ '^[rygb][0-9]$' and (l ->> 'left')::int = 108 - 14 - 1
  from public.table_look(:'c') l), 'seven cards each, a number on the table, only your own hand');
reset role;
select test.ok((select count(*) = 108 and count(distinct x) = 54 from (select jsonb_array_elements_text(h) x from porch_private.table_cards, jsonb_array_elements(hands) h where game_id = :'c'
  union all select unnest(deck) from porch_private.table_cards where game_id = :'c' union all select top from public.table_games where id = :'c') a), 'all 108 cards, none twice too often');

-- snakes: one roll moves as far as the dice says, then up or down
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.snakes_roll(:'s') as r \gset
select test.ok((:'r'::jsonb -> 'last' ->> 'step')::int = (:'r'::jsonb -> 'last' ->> 'n')::int and (:'r'::jsonb -> 'places' ->> 0)::int = (:'r'::jsonb -> 'last' ->> 'to')::int, 'a roll moves the piece');
select test.ok((:'r'::jsonb ->> 'turn')::int = case when (:'r'::jsonb -> 'last' ->> 'n')::int = 6 then 0 else 1 end, 'a 6 rolls again, else the turn passes');
reset role;
select test.ok(porch_private.snakes_to(4) = 25 and porch_private.snakes_to(98) = 65 and porch_private.snakes_to(5) = 5 and porch_private.snakes_to(100) = 100, 'ladders go up, snakes go down');
-- from 99 only a 1 ends it
update public.table_games set places = array[99, 3], turn = 0, sixes = 0 where id = :'s';
set role authenticated;
select public.snakes_roll(:'s') as r \gset
select test.ok(case when (:'r'::jsonb -> 'last' ->> 'n')::int = 1 then :'r'::jsonb ->> 'status' = 'won' and :'r'::jsonb ->> 'winner' = :'p_bob'
  else (:'r'::jsonb -> 'places' ->> 0)::int = 99 and :'r'::jsonb ->> 'status' = 'playing' end, 'the exact number is needed to reach 100');
reset role;

-- cards
select pg_temp.hands(:'c', '[["r5","y5","gS","bR","rD","w","wF","b1"],["g1","g2","y3"]]', 'r7', 'r', 0);
set role authenticated;
select test.expect_error(format($$select public.cards_play(%L, 'y5')$$, :'c'), 'bad_move');
select test.expect_error(format($$select public.cards_play(%L, 'r9')$$, :'c'), 'bad_move');
select test.expect_error(format($$select public.cards_play(%L, 'w')$$, :'c'), 'pick_color');
select test.expect_error(format($$select public.cards_pass(%L)$$, :'c'), 'bad_move');
select public.cards_play(:'c', 'r5') as r \gset
select test.ok(:'r'::jsonb ->> 'top' = 'r5' and (:'r'::jsonb ->> 'turn')::int = 1 and (:'r'::jsonb -> 'counts' ->> 0)::int = 7, 'a card of the same colour goes on it');
reset role;
select pg_temp.hands(:'c', '[["y5","gS","bR","rD","w"],["g1","g2","y3"]]', 'r5', 'r', 0);
set role authenticated;
select test.ok((select (l ->> 'turn')::int = 1 from public.cards_play(:'c', 'y5') l), 'the same number goes on any colour');
reset role;
select pg_temp.hands(:'c', '[["y5","gS","bR","rD","w"],["g1","g2","y3"]]', 'r5', 'r', 0);
set role authenticated;
select public.cards_play(:'c', 'rD') as r \gset
select test.ok((:'r'::jsonb -> 'counts' ->> 1)::int = 5 and (:'r'::jsonb ->> 'turn')::int = 0, 'draw two: the next one draws and waits');
reset role;
select pg_temp.hands(:'c', '[["gS","bR","wF","y1"],["g1","g2","y3"]]', 'b5', 'b', 0);
set role authenticated;
select test.ok((select (l ->> 'turn')::int = 0 from public.cards_play(:'c', 'bR') l), 'turning round between two gives another turn');
select public.cards_play(:'c', 'wF', 'g') as r \gset
select test.ok(:'r'::jsonb ->> 'color' = 'g' and (:'r'::jsonb -> 'counts' ->> 1)::int = 7 and (:'r'::jsonb ->> 'turn')::int = 0, 'any colour and draw four');
select public.cards_play(:'c', 'gS', null, false) as r \gset
select test.ok((:'r'::jsonb -> 'counts' ->> 0)::int = 3 and (:'r'::jsonb -> 'last' ->> 'forgot')::boolean and (:'r'::jsonb ->> 'turn')::int = 0, 'forgetting to say last card costs two');
reset role;
-- drawing: what fits may be played, what doesn't passes the turn
select pg_temp.hands(:'c', '[["y1"],["g1","g2"]]', 'b5', 'b', 0);
update porch_private.table_cards set deck = array['b2', 'y9'] || deck where game_id = :'c';
set role authenticated;
select public.cards_draw(:'c') as r \gset
select test.ok(:'r'::jsonb ->> 'drawn' = 'b2' and (:'r'::jsonb ->> 'turn')::int = 0, 'a drawn card that fits may be played');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select l -> 'drawn' = 'null'::jsonb and l ->> 'hand' not like '%b2%' from public.table_look(:'c') l), 'the other player does not see it');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.cards_draw(%L)$$, :'c'), 'bad_move');
select test.ok((select (l ->> 'turn')::int = 1 from public.cards_pass(:'c') l), 'keeping it passes the turn');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select (l ->> 'turn')::int = 0 and l ->> 'got' = 'y9' from public.cards_draw(:'c') l), 'a drawn card that does not fit passes the turn');
reset role;
-- an empty deck is made of the played cards
select pg_temp.hands(:'c', '[["y1"],["g1","g2"]]', 'b5', 'b', 0);
update porch_private.table_cards set deck = '{}', pile = array['r1'] where game_id = :'c';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select l ->> 'got' = 'r1' and (l ->> 'left')::int = 0 from public.cards_draw(:'c') l), 'the played cards are used again');
reset role;
select pg_temp.hands(:'c', '[["b1"],["g1","g2"]]', 'b5', 'b', 0);
set role authenticated;
select test.ok((select l ->> 'status' = 'won' and l ->> 'winner' = :'p_bob' from public.cards_play(:'c', 'b1') l), 'no cards left wins');
select test.expect_error(format($$select public.cards_draw(%L)$$, :'c'), 'game_over');
select public.table_hide(:'c');
-- leaving
select public.table_start('cards', array[:'p_alice']::uuid[]) as d \gset
select public.table_leave(:'d');
select test.ok((select status = 'cancelled' from public.table_games where id = :'d'), 'leaving before the first move cancels');
select public.table_start('cards', array[:'p_alice']::uuid[]) as d \gset
select public.cards_draw(:'d') \g /dev/null
select public.table_leave(:'d');
select test.ok((select status = 'won' and winner = :'p_alice' from public.table_games where id = :'d'), 'leaving later: the one left wins');
reset role;
rollback;
