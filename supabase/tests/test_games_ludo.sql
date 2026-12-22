-- 075: Ludo: the database rolls, checks moves, captures, extra turns, leaving.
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
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.ludo_start(array[%L]::uuid[])$$, :'p_carol'), 'friends_only');
select public.ludo_start(array[:'p_alice']::uuid[]) as g \gset
select test.ok((select seats = array[0, 2] and pieces = array_fill(-1, array[8]) from public.ludo_games where id = :'g'), 'two players: red and yellow, all pieces in the yard');
-- nobody else can see it
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) = 0 from public.ludo_games where id = :'g'), 'others cannot see the game');
select test.expect_error(format($$select public.ludo_roll(%L)$$, :'g'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.ludo_roll(%L)$$, :'g'), 'not_your_turn');
select test.expect_error(format($$update public.ludo_games set winner = %L where id = %L$$, :'p_alice', :'g'), 'permission denied');
reset role;

-- moves, with the dice set by hand (the roll itself is random)
-- bob's piece 0 out with a 6, then an extra turn
update public.ludo_games set dice = 6 where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.ludo_move(%L, 5)$$, :'g'), 'bad_move');
select test.ok((select pieces[1] = 0 and turn = 0 and dice is null from public.ludo_move(:'g', 0)), 'a 6 brings a piece out and gives another roll');
reset role;
update public.ludo_games set dice = 3, sixes = 0 where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select pieces[1] = 3 and turn = 1 from public.ludo_move(:'g', 0)), 'a 3 moves it 3 and the turn passes');
reset role;
-- capture: bob's piece on his square 5 = global 5; alice (yellow) moving to her square 31 = global (26 + 31) % 52 = 5
update public.ludo_games set pieces[1] = 5, pieces[5] = 29, dice = 2, turn = 1 where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select pieces[1] = -1 and pieces[5] = 31 and turn = 1 from public.ludo_move(:'g', 0)), 'landing on a piece sends it home and gives another roll');
reset role;
-- no capture on a safe square (global 8: bob's square 8, alice's square 34)
update public.ludo_games set pieces[1] = 8, pieces[5] = 31, dice = 3, turn = 1 where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select pieces[1] = 8 and pieces[5] = 34 from public.ludo_move(:'g', 0)), 'safe squares protect');
reset role;
-- exact roll needed for home; all four home wins
update public.ludo_games set pieces[5:8] = array[54, 56, 56, 56], dice = 3, turn = 1 where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.ludo_move(%L, 0)$$, :'g'), 'bad_move');
reset role;
update public.ludo_games set dice = 2 where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select status = 'won' and winner = :'p_alice' from public.ludo_move(:'g', 0)), 'all four home wins');
select public.ludo_hide(:'g');
select test.ok((select :'p_alice' = any (hidden_by) from public.ludo_games where id = :'g'), 'finished games can be removed');

-- leaving before any move cancels; a roll with nothing to move passes the turn
select set_config('request.jwt.claim.sub', :'bob', false);
select public.ludo_start(array[:'p_alice']::uuid[]) as g2 \gset
select public.ludo_roll(:'g2');
select test.ok((select (last_roll = 6 and dice = 6 and turn = 0) or (last_roll < 6 and dice is null and turn = 1) from public.ludo_games where id = :'g2'), 'a roll with nothing to move passes the turn');
select public.ludo_leave(:'g2');
select test.ok((select status = 'cancelled' from public.ludo_games where id = :'g2'), 'leaving before any move cancels');
reset role;
rollback;
