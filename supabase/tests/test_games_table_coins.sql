-- 204: Snakes and ladders and Last card with coins and with somebody new.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') or blocked in (:'p_bob', :'p_alice', :'p_carol');
delete from public.friendships where :'p_bob' in (requester, addressee) and (:'p_alice' in (requester, addressee) or :'p_carol' in (requester, addressee));
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted'), (:'p_bob', :'p_carol', 'accepted');
delete from public.table_games; delete from public.game_matches; delete from public.ludo_games; delete from public.game_queue;
insert into public.coin_balances (profile_id, balance) values (:'p_bob', 100), (:'p_alice', 100) on conflict (profile_id) do update set balance = excluded.balance;
create function pg_temp.has(a bigint, b bigint) returns boolean language sql security definer as $$
  select (select balance from public.coin_balances c join public.profiles p on p.id = c.profile_id where p.username = 'bob') = a and (select balance from public.coin_balances c join public.profiles p on p.id = c.profile_id where p.username = 'alice') = b $$;
create function pg_temp.hand(g uuid, k int) returns jsonb language sql security definer as $$ select hands -> k from porch_private.table_cards where game_id = g $$;
create function pg_temp.start(k text, b uuid, a uuid, ub uuid, ua uuid) returns uuid language plpgsql as $$
declare v uuid; h jsonb;
begin
  perform set_config('request.jwt.claim.sub', ub::text, false); v := public.table_start(k, array[a]); perform public.coin_match(v, 10);
  h := pg_temp.hand(v, 0);
  perform set_config('request.jwt.claim.sub', ua::text, false); perform public.coin_match(v, 10, true);
  if k = 'cards' and pg_temp.hand(v, 0) = h then raise exception 'the same cards again'; end if;
  return v;
end $$;
set role authenticated;

-- with a friend: asked, taken back, asked, yes
select set_config('request.jwt.claim.sub', :'bob', false);
select public.table_start('snakes', array[:'p_alice', :'p_carol']::uuid[]) as three \gset
select test.expect_error(format($$select public.coin_match(%L, 10)$$, :'three'), 'coin_match_no');
select public.table_start('snakes', array[:'p_alice']::uuid[]) as a \gset
select test.expect_error(format($$select public.coin_match(%L, 101)$$, :'a'), 'not_enough_coins');
select public.coin_match(:'a', 10); select public.coin_match(:'a', 0);
select test.ok((select coins = 0 and coins_state is null from public.table_games where id = :'a'), 'taken back');
select public.coin_match(:'a', 10);
select test.expect_error(format($$select public.coin_match(%L, 10, true)$$, :'a'), 'coin_match_changed');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format($$select public.coin_match(%L, 10, true)$$, :'a'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.coin_match(:'a', 10, true);
select test.ok(pg_temp.has(90, 90), 'both put in');
select public.table_leave(:'a'); select public.table_leave(:'a');
select test.ok(pg_temp.has(100, 100), 'before the first roll: both back, once');

-- rolled: leaving loses
select pg_temp.start('snakes', :'p_bob', :'p_alice', :'bob', :'alice') as b \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select 1 from public.snakes_roll(:'b');
select test.expect_error(format($$select public.coin_match(%L, 5)$$, :'b'), 'coin_match_late');
select public.table_leave(:'b');
select test.ok(pg_temp.has(90, 110) and (select coins_state = 'won' and winner = :'p_alice' from public.table_games where id = :'b'), 'leaving after a roll gives the coins to the other');
-- reaching 100 wins them
reset role; update public.coin_balances set balance = 100 where profile_id in (:'p_bob', :'p_alice'); set role authenticated;
select pg_temp.start('snakes', :'p_bob', :'p_alice', :'bob', :'alice') as c \gset
reset role; update public.table_games set places = array[99, 3] where id = :'c';
create function pg_temp.play(g uuid) returns void language plpgsql as $$ begin
  for i in 1 .. 2000 loop
    exit when (select status from public.table_games where id = g) = 'won';
    perform set_config('request.jwt.claim.sub', (select o.owner_id::text from public.table_games t join public.profile_owners o on o.profile_id = t.players[t.turn + 1] where t.id = g), false);
    perform public.snakes_roll(g);
  end loop; end $$;
select pg_temp.play(:'c');
select test.ok((select status = 'won' and coins_state = 'won' and pg_temp.has(case when winner = :'p_bob' then 110 else 90 end, case when winner = :'p_alice' then 110 else 90 end) from public.table_games where id = :'c'), 'who reaches 100 gets all the coins');

-- Last card: new cards after the yes, and the first player can't look at them and then take the coins back
update public.coin_balances set balance = 100 where profile_id in (:'p_bob', :'p_alice'); set role authenticated;
select pg_temp.start('cards', :'p_bob', :'p_alice', :'bob', :'alice') as d \gset
select test.ok((select jsonb_array_length(l -> 'hand') = 0 and l -> 'counts' = '[7, 7]' from public.table_look(:'d') l), 'the second player''s cards come after the first move');
select public.table_leave(:'d');
select test.ok(pg_temp.has(100, 100), 'so they can still go');
select pg_temp.start('cards', :'p_bob', :'p_alice', :'bob', :'alice') as e \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select jsonb_array_length(l -> 'hand') = 7 and (l ->> 'seen')::boolean from public.table_look(:'e') l), 'the first player sees theirs');
select public.table_leave(:'e');
select test.ok(pg_temp.has(90, 110) and (select winner = :'p_alice' from public.table_games where id = :'e'), 'and then leaving is losing');
-- not looked yet: back
select pg_temp.start('cards', :'p_bob', :'p_alice', :'bob', :'alice') as f \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select public.table_leave(:'f');
select test.ok(pg_temp.has(90, 110), 'who saw nothing gets the coins back');
-- after the first move everybody has cards
select pg_temp.start('cards', :'p_bob', :'p_alice', :'bob', :'alice') as g \gset
select set_config('request.jwt.claim.sub', :'bob', false);
select 1 from public.cards_draw(:'g');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select jsonb_array_length(l -> 'hand') = 7 from public.table_look(:'g') l), 'seven cards after the first move');
-- she stops playing: after a day he wins, not before
reset role; update public.table_games set turn = 1, drew = false, moves = 3, updated_at = now() - interval '23 hours' where id = :'g'; set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.game_claim(%L)$$, :'g'), 'too_early');
reset role; update public.table_games set updated_at = now() - interval '25 hours' where id = :'g'; set role authenticated;
select public.game_claim(:'g');
select test.ok(pg_temp.has(100, 100), 'who stops loses the coins, once');
reset role; select test.ok((select count(distinct x) = 54 and count(*) = 108 from (select jsonb_array_elements_text(h) x from porch_private.table_cards, jsonb_array_elements(hands) h where game_id = :'f'
  union all select unnest(deck) from porch_private.table_cards where game_id = :'f' union all select top from public.table_games where id = :'f') a), 'all 108 cards after dealing again');

-- somebody new: both games, with and without coins
delete from public.table_games; set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false); select public.game_find('snakes', true);
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.game_find('cards', true) is null, 'another game never meets');
select public.game_find('snakes', true) as h \gset
select test.ok((select quick and coins = 0 and places = array[0, 0] and array_position(players, :'p_bob') is not null from public.table_games where id = :'h'), 'Snakes with somebody new');
select public.game_say(:'h', 'hi'); select test.ok((select said ->> 'say' = 'hi' from public.table_games where id = :'h'), 'the ready-made lines');
select test.expect_error(format($$select public.game_say(%L, 'my own words')$$, :'h'), 'bad_line');
select set_config('request.jwt.claim.sub', :'bob', false); select public.coin_find('cards', 30, true);
select set_config('request.jwt.claim.sub', :'alice', false); select public.coin_find('cards', 50, true) as i \gset
select test.ok((select quick and coins = 30 and coins_state = 'on' and counts = array[7, 7] and top is not null and not seen from public.table_games where id = :'i') and pg_temp.has(70, 70), 'Last card for coins: the smaller amount');
-- the one who begins never comes: cancelled, both back
select set_config('request.jwt.claim.sub', case when players[1] = :'p_bob' then :'alice' else :'bob' end, false) from public.table_games where id = :'i';
reset role; update public.table_games set updated_at = now() - interval '6 minutes' where id = :'i'; set role authenticated;
select public.game_claim(:'i');
select test.ok(pg_temp.has(100, 100), 'who never came: both back');
select test.expect_error(format($$update public.table_games set coins = 5 where id = %L$$, :'i'), 'permission denied');
select test.expect_error(format($$select porch_private.cards_deal(%L)$$, :'i'), 'permission denied');
reset role;
rollback;
