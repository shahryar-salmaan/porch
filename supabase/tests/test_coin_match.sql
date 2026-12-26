-- 142: Coin match. Coins are never made or lost, whichever way a game ends.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') or blocked in (:'p_bob', :'p_alice');
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
delete from public.game_matches; delete from public.ludo_games;
insert into public.coin_balances (profile_id, balance) values (:'p_bob', 100), (:'p_alice', 30) on conflict (profile_id) do update set balance = excluded.balance;
create function pg_temp.has(p uuid, n bigint) returns boolean language sql security definer as $$ select balance = n from public.coin_balances where profile_id = p $$;
create function pg_temp.total() returns bigint language sql security definer as $$ select sum(balance)::bigint from public.coin_balances $$;
select pg_temp.total() as before \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_start(:'p_alice', 'tictactoe') as g \gset
select test.expect_error(format($$select public.coin_match(%L, 51)$$, :'g'), 'bad_amount');
select test.expect_error(format($$select public.coin_match(%L, -5)$$, :'g'), 'bad_amount');
select public.coin_match(:'g', 20);
select test.expect_error(format($$select public.coin_match(%L, 20, true)$$, :'g'), 'coin_match_changed');
select test.ok(pg_temp.has(:'p_bob', 100), 'asking takes nothing');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.coin_match(%L, 10, true)$$, :'g'), 'coin_match_changed');
select public.coin_match(:'g', 20, true);
select test.ok(pg_temp.has(:'p_bob', 80) and pg_temp.has(:'p_alice', 10), 'both put in the same');
select test.expect_error(format($$select public.coin_match(%L, 20, true)$$, :'g'), 'coin_match_late');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_move(:'g', 0);
select set_config('request.jwt.claim.sub', :'alice', false); select public.game_move(:'g', 3);
select set_config('request.jwt.claim.sub', :'bob', false); select public.game_move(:'g', 1);
select set_config('request.jwt.claim.sub', :'alice', false); select public.game_move(:'g', 4);
select set_config('request.jwt.claim.sub', :'bob', false); select public.game_move(:'g', 2);
select test.ok(pg_temp.has(:'p_bob', 120) and pg_temp.has(:'p_alice', 10), 'the winner takes both parts');
select test.ok((select coins_state = 'won' from public.game_matches where id = :'g'), 'and it is marked as paid');
select public.game_resign(:'g');
select test.ok(pg_temp.has(:'p_bob', 120), 'only once');

-- not enough coins, no, and too late
select public.game_start(:'p_alice', 'four') as f \gset
select public.coin_match(:'f', 40);
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.coin_match(%L, 40, true)$$, :'f'), 'not_enough_coins');
select test.ok(pg_temp.has(:'p_bob', 120) and pg_temp.has(:'p_alice', 10), 'then nobody pays');
select public.coin_match(:'f', null, false);
select test.ok((select coins = 0 and coins_state is null from public.game_matches where id = :'f'), 'you can say no');
select public.coin_match(:'f', 5);
select set_config('request.jwt.claim.sub', :'bob', false);
select public.coin_match(:'f', 5, true);
select public.game_resign(:'f');
select test.ok(pg_temp.has(:'p_bob', 120) and pg_temp.has(:'p_alice', 10), 'a game cancelled before a move gives everyone their own back');
select public.game_start(:'p_alice', 'chess') as c \gset
select test.expect_error(format($$select public.coin_match(%L, 5)$$, :'c'), 'coin_match_no');

-- Ludo, and someone who stops playing
select public.ludo_start(array[:'p_alice'::uuid]) as l \gset
select public.coin_match(:'l', 10);
select set_config('request.jwt.claim.sub', :'alice', false);
select public.coin_match(:'l', 10, true);
select test.ok(pg_temp.has(:'p_alice', 0), 'Ludo for two');
select test.expect_error(format($$select public.game_claim(%L)$$, :'l'), 'too_early');
reset role;
update public.ludo_games set moves = 6, turn = 0, updated_at = now() - interval '2 hours' where id = :'l';
set role authenticated;
select test.expect_error(format($$select public.game_claim(%L)$$, :'l'), 'too_early');
reset role;
update public.ludo_games set updated_at = now() - interval '25 hours' where id = :'l';
set role authenticated;
select public.game_claim(:'l');
select test.ok(pg_temp.has(:'p_alice', 20) and pg_temp.has(:'p_bob', 110), 'after a day without a move the other wins');

-- a game that disappears
select public.game_start(:'p_bob', 'tictactoe') as d \gset
select public.coin_match(:'d', 5);
select set_config('request.jwt.claim.sub', :'bob', false);
select public.coin_match(:'d', 5, true);
reset role;
delete from public.game_matches where id = :'d';
select test.ok(pg_temp.has(:'p_alice', 20) and pg_temp.has(:'p_bob', 110), 'coins come back when a game disappears');
select test.ok(pg_temp.total() = :before, 'no coins made or lost');

-- the owner's limits
insert into public.coin_ledger (profile_id, amount, kind) select :'p_bob', -1, 'match_in' from generate_series(1, 5);
set role authenticated;
select public.game_start(:'p_alice', 'tictactoe') as e \gset
select test.expect_error(format($$select public.coin_match(%L, 5)$$, :'e'), 'coin_match_enough');
select test.ok((public.coin_match_info() ->> 'left')::int = 0 and (public.coin_match_info() ->> 'most')::int = 50, 'the app knows the limits');
select test.expect_error(format($$update public.game_matches set coins_state = 'on' where id = %L$$, :'e'), 'permission denied');
reset role; set role anon;
select test.expect_error($$select public.coin_match_info()$$, 'permission denied');
reset role;
rollback;
