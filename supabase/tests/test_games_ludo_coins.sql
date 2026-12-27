-- 163: once the dice of a Ludo Coin match are rolled nobody can take their coins back.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') or blocked in (:'p_bob', :'p_alice');
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
delete from public.game_matches; delete from public.ludo_games;
insert into public.coin_balances (profile_id, balance) values (:'p_bob', 100), (:'p_alice', 100) on conflict (profile_id) do update set balance = excluded.balance;
create function pg_temp.has(p uuid, n bigint) returns boolean language sql security definer as $$ select balance = n from public.coin_balances where profile_id = p $$;
create function pg_temp.start(a uuid, b uuid, ua uuid, ub uuid) returns uuid language plpgsql as $$
declare v uuid;
begin
  perform set_config('request.jwt.claim.sub', ua::text, false); v := public.ludo_start(array[b]); perform public.coin_match(v, 10);
  perform set_config('request.jwt.claim.sub', ub::text, false); perform public.coin_match(v, 10, true);
  return v;
end $$;
set role authenticated;

-- nobody rolled yet: cancelling gives both their coins back, as before
select pg_temp.start(:'p_bob', :'p_alice', :'bob', :'alice') as a \gset
select test.ok(pg_temp.has(:'p_bob', 90) and pg_temp.has(:'p_alice', 90), 'both put in');
select public.ludo_leave(:'a');
select test.ok(pg_temp.has(:'p_bob', 100) and pg_temp.has(:'p_alice', 100), 'before the dice: both back');

-- bob rolls: now nobody can cancel
select pg_temp.start(:'p_bob', :'p_alice', :'bob', :'alice') as b \gset
reset role; update public.ludo_games set turn = array_position(players, :'p_bob'::uuid) - 1 where id = :'b'; set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select 1 from public.ludo_roll(:'b');
select test.ok((select rolled = 1 << last_by and moves = 0 from public.ludo_games where id = :'b'), 'who rolled is kept');
select test.expect_error(format($$select public.ludo_leave(%L)$$, :'b'), 'coin_match_late');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.ludo_leave(%L)$$, :'b'), 'coin_match_late');
select test.ok(pg_temp.has(:'p_bob', 90) and pg_temp.has(:'p_alice', 90), 'the coins stay in');

-- alice never rolled and never comes back: both get theirs back
reset role; update public.ludo_games set dice = null, turn = array_position(players, :'p_alice'::uuid) - 1, updated_at = now() - interval '25 hours' where id = :'b'; set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_claim(:'b');
select test.ok(pg_temp.has(:'p_bob', 100) and pg_temp.has(:'p_alice', 100), 'who never came: both back');

-- alice rolled and then stops: bob wins, although no piece moved
select pg_temp.start(:'p_bob', :'p_alice', :'bob', :'alice') as c \gset
reset role; update public.ludo_games set turn = array_position(players, :'p_alice'::uuid) - 1 where id = :'c'; set role authenticated;
select 1 from public.ludo_roll(:'c');
reset role; update public.ludo_games set dice = null, turn = array_position(players, :'p_alice'::uuid) - 1, updated_at = now() - interval '25 hours' where id = :'c'; set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_claim(:'c');
select test.ok(pg_temp.has(:'p_bob', 110) and pg_temp.has(:'p_alice', 90), 'who rolled and stopped loses');

-- without coins nothing changed
select public.ludo_start(array[:'p_alice'::uuid]) as d \gset
reset role; update public.ludo_games set turn = array_position(players, :'p_bob'::uuid) - 1 where id = :'d'; set role authenticated;
select 1 from public.ludo_roll(:'d');
select public.ludo_leave(:'d');
select test.ok((select status = 'cancelled' from public.ludo_games where id = :'d'), 'without coins: cancelled');
-- 164: giving up right after the first roll: the game ends at once, the other player gets the coins
reset role; update public.coin_balances set balance = 100 where profile_id in (:'p_bob', :'p_alice'); set role authenticated;
select pg_temp.start(:'p_bob', :'p_alice', :'bob', :'alice') as e \gset
reset role; update public.ludo_games set turn = array_position(players, :'p_alice'::uuid) - 1 where id = :'e'; set role authenticated;
select 1 from public.ludo_roll(:'e');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.ludo_give_up(:'e'); select public.ludo_give_up(:'e');
select test.ok(pg_temp.has(:'p_bob', 90) and pg_temp.has(:'p_alice', 110), 'giving up: the other gets the coins, once');
select test.ok((select status = 'won' and winner = :'p_alice' and coins_state = 'won' from public.ludo_games where id = :'e'), 'and the game is over');
select pg_temp.start(:'p_bob', :'p_alice', :'bob', :'alice') as h \gset
select public.ludo_give_up(:'h');
select test.ok(pg_temp.has(:'p_bob', 90) and pg_temp.has(:'p_alice', 110), 'before the dice it only cancels');
reset role; set role anon;
select test.expect_error(format($$select public.ludo_give_up(%L)$$, :'h'), 'permission denied');
reset role; set role authenticated;

-- the other games: from the first move on, giving up means the other wins the coins (chess decides its moves itself, 150)
reset role; update public.coin_balances set balance = 100 where profile_id in (:'p_bob', :'p_alice'); set role authenticated;
create function pg_temp.gives_up(k text, b uuid, ub uuid, ua uuid) returns boolean language plpgsql as $$
declare v uuid; g public.game_matches; first uuid; begin
  perform set_config('request.jwt.claim.sub', ub::text, false); v := public.game_start(b, k); perform public.coin_match(v, 10);
  perform set_config('request.jwt.claim.sub', ua::text, false); perform public.coin_match(v, 10, true);
  select * into g from public.game_matches where id = v;
  first := case when (case g.turn when 'x' then g.x_id else g.o_id end) = b then ua else ub end;
  perform set_config('request.jwt.claim.sub', first::text, false);
  if k = 'chess' then perform public.game_chess_move(v, 'f2f3', 'rnbqkbnr/pppppppp/8/8/8/5P2/PPPPP1PP/RNBQKBNR b KQkq - 0 1'); else perform public.game_move(v, 0); end if;
  perform public.game_resign(v);
  select * into g from public.game_matches where id = v;
  return g.moves = 1 and g.status = 'resigned' and g.coins_state = 'won' and g.winner is not null;
end $$;
select test.ok(pg_temp.gives_up(k, :'p_alice', :'bob', :'alice'), k || ': giving up after one move loses the coins') from unnest(array['tictactoe', 'four', 'chess']) k;
rollback;
