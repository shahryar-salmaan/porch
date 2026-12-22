-- 072: no double games, invitations carry the game, cancel before the first move, remove finished games.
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
select public.game_start(:'p_alice', 'tictactoe') as g \gset
select test.ok(exists (select 1 from public.messages where sender_id = :'p_bob' and body like '%[game:' || :'g' || ']'), 'the invitation names the game');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.game_start(:'p_bob', 'tictactoe') = :'g'::uuid, 'the other player starting the same game opens the one going');
select test.ok((select count(*) from public.game_matches where status = 'playing' and kind = 'tictactoe') = 1, 'no double game');
select test.expect_error(format($$select public.game_hide(%L)$$, :'g'), 'game_still_playing');
select public.game_resign(:'g');
select test.ok((select status = 'cancelled' and winner is null from public.game_matches where id = :'g'), 'giving up before any move cancels it');
select public.game_hide(:'g');
select test.ok((select :'p_alice'::uuid = any (hidden_by) and not (:'p_bob'::uuid = any (hidden_by)) from public.game_matches where id = :'g'), 'removed from your list only');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_start(:'p_alice', 'tictactoe') as g2 \gset
select test.ok(:'g2' <> :'g', 'a new game after the last one ended');
select test.ok(exists (select 1 from public.messages where sender_id = :'p_bob' and body like '🎮 Rematch!%'), 'the second one is a rematch');
reset role;
rollback;
