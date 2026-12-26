-- 145: finding somebody for a Coin match, with any amount.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') or blocked in (:'p_bob', :'p_alice');
delete from public.game_matches; delete from public.ludo_games; delete from public.game_queue;
delete from public.coin_ledger where profile_id in (:'p_bob', :'p_alice');
insert into public.coin_balances (profile_id, balance) values (:'p_bob', 250000), (:'p_alice', 90000) on conflict (profile_id) do update set balance = excluded.balance;
create function pg_temp.has(p uuid, n bigint) returns boolean language sql security definer as $$ select balance = n from public.coin_balances where profile_id = p $$;
create function pg_temp.st(g uuid, s text) returns boolean language sql security definer as $$ select coins_state = s from public.game_matches where id = g $$;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error($$select public.coin_find('chess', 10, true)$$, 'coin_match_no');
select test.expect_error($$select public.coin_find('four', 250001, true)$$, 'not_enough_coins');
select test.expect_error($$select public.coin_find('four', 0, true)$$, 'bad_amount');
select test.expect_error($$select public.coin_find('four', null, true)$$, 'bad_amount');
select test.ok(public.coin_find('four', 250000, true) is null, 'nobody yet');
-- someone who looks for a normal game isn't given a Coin match
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.game_find('four', true) is null, 'a normal search never meets a coin search');
select test.ok(public.coin_find('four', 90000, true) is not null, 'two who both want one meet');
select id as g from public.game_matches limit 1 \gset
select test.ok(pg_temp.has(:'p_bob', 160000) and pg_temp.has(:'p_alice', 0), 'the smaller amount counts, from both');
select test.ok(pg_temp.st(:'g', 'on'), 'and the match is on');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.coin_find('four', 250000) = :'g', 'the one who waited gets the same game');
-- nobody made a move: everything back, and it doesn't count for the day
select public.game_resign(:'g');
select test.ok(pg_temp.has(:'p_bob', 250000) and pg_temp.has(:'p_alice', 90000), 'cancelled before a move: all back');
select test.ok((public.coin_match_info() ->> 'left')::int = 5, 'and it does not count for today');
-- Ludo, and somebody who spent the coins while waiting isn't matched
select public.coin_find('ludo', 1000, true);
reset role; update public.coin_balances set balance = 5 where profile_id = :'p_bob'; set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.coin_find('ludo', 1000, true) is null, 'their coins are gone');
reset role; update public.coin_balances set balance = 250000 where profile_id = :'p_bob'; set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.coin_find('ludo', 500, true) is not null, 'Ludo too');
select test.ok(pg_temp.has(:'p_bob', 249500) and pg_temp.has(:'p_alice', 89500), '500 each');
-- a friend's game with a big amount
select test.ok((public.coin_match_info() ->> 'most')::int = 1000000000, 'no small limit any more');
select test.expect_error($$select porch_private.game_look('four', true, 5)$$, 'permission denied');
reset role; set role anon;
select test.expect_error($$select public.coin_find('four', 5, true)$$, 'permission denied');
reset role;
rollback;
