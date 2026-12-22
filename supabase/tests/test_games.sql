-- 065: games with friends; the database keeps the rules.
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

select test.ok(public.game_result('tictactoe', 'xxx.oo...') = 'x', 'three in a row wins');
select test.ok(public.game_result('tictactoe', 'xoxxoooxx') = 'draw', 'a full board with no line is a draw');
select test.ok(public.game_result('four', repeat('.', 35) || 'oooo...') = 'o', 'four across');
select test.ok(public.game_result('four', repeat('.', 7) || '...x...' || '..x....' || '.x.....' || 'x......' || repeat('.', 7)) = 'x', 'four on a slant');
select test.ok(public.game_result('four', repeat('.', 39) || 'xxx') is null, 'three is not enough');

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.game_start(%L, 'tictactoe')$$, :'p_carol'), 'friends_only');
select public.game_start(:'p_alice', 'tictactoe') as g \gset
select test.ok(exists (select 1 from public.messages where sender_id = :'p_bob' and body like '🎮%'), 'the friend is told in your chat');
select public.game_move(:'g', 4);
select test.expect_error(format($$select public.game_move(%L, 0)$$, :'g'), 'not_your_turn');
select test.expect_error(format($$update public.game_matches set winner = %L where id = %L$$, :'p_bob', :'g'), 'permission denied');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.game_move(%L, 4)$$, :'g'), 'bad_move');
select public.game_move(:'g', 0);
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_move(:'g', 3);
select set_config('request.jwt.claim.sub', :'alice', false);
select public.game_move(:'g', 1);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select status = 'won' and winner = :'p_bob' from public.game_move(:'g', 5)), 'bob wins across the middle');
select test.expect_error(format($$select public.game_move(%L, 8)$$, :'g'), 'game_over');

-- four in a row: pieces drop to the bottom
select public.game_start(:'p_alice', 'four') as f \gset
select test.ok((select last_cell = 38 from public.game_move(:'f', 3)), 'drops to the bottom row');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select last_cell = 31 from public.game_move(:'f', 3)), 'lands on top of the last one');
select public.game_resign(:'f');
select test.ok((select status = 'resigned' and winner = :'p_bob' from public.game_matches where id = :'f'), 'giving up hands the win over');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists (select 1 from public.game_matches), 'other people cannot see the games');
select test.expect_error(format($$select public.game_move(%L, 1)$$, :'g'), 'not_allowed');
reset role;
rollback;
