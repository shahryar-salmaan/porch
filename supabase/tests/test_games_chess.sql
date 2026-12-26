-- 074: chess with friends: turns, well-formed moves, checkmate ends it.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') and blocked in (:'p_bob', :'p_alice');
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_start(:'p_alice', 'chess') as g \gset
select test.ok((select board like 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w%' from public.game_matches where id = :'g'), 'starts from the usual position');
select test.expect_error(format($$select public.game_move(%L, 4)$$, :'g'), 'bad_move');
select test.expect_error(format($$select public.game_chess_move(%L, 'e2e5', 'rnbqkbnr/pppppppp/8/4P3/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1')$$, :'g'), 'bad_move');   -- not how a pawn moves
select public.game_chess_move(:'g', 'f2f3', 'rnbqkbnr/pppppppp/8/8/8/5P2/PPPPP1PP/RNBQKBNR b KQkq - 0 1');
select test.expect_error(format($$select public.game_chess_move(%L, 'g2g4', 'x')$$, :'g'), 'not_your_turn');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.game_chess_move(:'g', 'e7e5', 'rnbqkbnr/pppp1ppp/8/4p3/8/5P2/PPPPP1PP/RNBQKBNR w KQkq e6 0 2');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_chess_move(:'g', 'g2g4', 'rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select status = 'won' and winner = :'p_alice' and history = 'f2f3 e7e5 g2g4 d8h4' and last_cell = 39
                  from public.game_chess_move(:'g', 'd8h4', 'rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3', 'checkmate')),
               'checkmate: the side that moved wins, moves are kept');
reset role;
rollback;
