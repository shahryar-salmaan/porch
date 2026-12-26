-- 150: the database knows the rules of chess, so chess can be a Coin match and nobody can fake a win.
begin;
-- every allowed move counted some moves deep: these numbers are known for these positions (castling, en passant, promotion, pins)
create function pg_temp.deep(p_fen text, d int) returns bigint language sql as $$
  select case when d = 1 then (select count(*) from porch_private.chess_moves(p_fen))
    else (select coalesce(sum(pg_temp.deep(porch_private.chess_play(p_fen, m), d - 1)), 0)::bigint from porch_private.chess_moves(p_fen) m) end $$;
select test.ok(pg_temp.deep('rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1', 3) = 8902, 'moves from the start');
select test.ok(pg_temp.deep('r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1', 2) = 2039, 'castling and more');
select test.ok(pg_temp.deep('8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1', 4) = 43238, 'en passant and pins');
select test.ok(pg_temp.deep('r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1', 3) = 9467, 'promotion');
select test.ok(pg_temp.deep('rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8', 2) = 1486, 'promotion with check');
-- the same text as the app writes (ChessTest.kt)
select test.ok(porch_private.chess_play('rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1', 'e2e4') = 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1', 'a first move');
select test.ok(porch_private.chess_play('r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 4 9', 'e8c8') = '2kr3r/8/8/8/8/8/8/R3K2R w KQ - 5 10', 'castling');
select test.ok(porch_private.chess_play('4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 3', 'e5d6') = '4k3/8/3P4/8/8/8/8/4K3 b - - 0 3', 'en passant');
select test.ok(porch_private.chess_play('r3k3/1P6/8/8/8/8/8/4K3 w q - 0 3', 'b7a8n') = 'N3k3/8/8/8/8/8/8/4K3 b - - 0 3', 'a pawn becomes a knight');
select test.ok(porch_private.chess_result('7k/5Q2/6K1/8/8/8/8/8 b - - 0 1') = 'stalemate', 'stalemate');
select test.ok(porch_private.chess_result('7k/6Q1/6K1/8/8/8/8/8 b - - 0 1') = 'checkmate', 'checkmate');
select test.ok(porch_private.chess_result('7k/8/6K1/8/8/8/8/6N1 b - - 0 1') = 'draw', 'too few pieces');
select test.ok(porch_private.chess_result('7k/8/6K1/8/8/8/8/6R1 b - - 100 90') = 'draw', '50 moves');
select test.ok(porch_private.chess_result('7k/8/6K1/8/8/8/8/6R1 b - - 99 90') is null, 'still going');

select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') or blocked in (:'p_bob', :'p_alice');
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
delete from public.game_matches; delete from public.ludo_games; delete from public.game_queue;
delete from public.coin_ledger where profile_id in (:'p_bob', :'p_alice');
insert into public.coin_balances (profile_id, balance) values (:'p_bob', 100), (:'p_alice', 100) on conflict (profile_id) do update set balance = excluded.balance;
create function pg_temp.has(p uuid, n bigint) returns boolean language sql security definer as $$ select balance = n from public.coin_balances where profile_id = p $$;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error($$select porch_private.chess_moves('8/8/8/8/8/8/8/8 w - - 0 1')$$, 'permission denied');
select public.game_start(:'p_alice', 'chess') as g \gset
select public.coin_match(:'g', 30);
select set_config('request.jwt.claim.sub', :'alice', false); select public.coin_match(:'g', 30, true);
select test.ok(pg_temp.has(:'p_bob', 70) and pg_temp.has(:'p_alice', 70), 'both put in the same');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.game_chess_move(%L, 'e2e5', 'x', 'checkmate')$$, :'g'), 'bad_move');
-- the app says "I won" with a made-up position: only the move counts
select test.ok((select status = 'playing' and winner is null and coins_state = 'on' and board = 'rnbqkbnr/pppppppp/8/8/8/5P2/PPPPP1PP/RNBQKBNR b KQkq - 0 1'
  from public.game_chess_move(:'g', 'f2f3', '7k/6Q1/6K1/8/8/8/8/8 b - - 0 1', 'checkmate')), 'a win can not be faked');
select set_config('request.jwt.claim.sub', :'alice', false); select public.game_chess_move(:'g', 'e7e5', '');
select set_config('request.jwt.claim.sub', :'bob', false); select public.game_chess_move(:'g', 'g2g4', '');
select set_config('request.jwt.claim.sub', :'alice', false);
-- and a real one counts even when the app doesn't say so
select test.ok((select status = 'won' and winner = :'p_alice' and coins_state = 'won' from public.game_chess_move(:'g', 'd8h4', '')), 'checkmate is seen here');
select test.ok(pg_temp.has(:'p_bob', 70) and pg_temp.has(:'p_alice', 130), 'the winner takes both parts');
-- finding somebody
select test.ok(public.coin_find('chess', 20, true) is null, 'waits');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.coin_find('chess', 50, true) as q \gset
select test.ok((select coins = 20 and coins_state = 'on' and kind = 'chess' from public.game_matches where id = :'q'), 'the smaller amount counts');
reset role;
rollback;
