-- 141: Quick match, ready-made lines, and someone who walks away.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') or blocked in (:'p_bob', :'p_alice', :'p_carol');
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
delete from public.game_queue;
insert into public.blocks (blocker, blocked) values (:'p_carol', :'p_bob');

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error($$select public.game_find('poker')$$, 'bad_game');
select test.expect_error(format($$insert into public.game_queue (profile_id, kind) values (%L, 'chess')$$, :'p_bob'), 'permission denied');
select test.ok(public.game_find('chess', true) is null, 'nobody else is waiting');
select test.ok(public.game_find('chess') is null, 'never matched with yourself');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(public.game_find('chess', true) is null, 'never someone in a block with you');
select public.game_find_stop();
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.game_find('four', true) is null, 'not someone waiting for another game');
select public.game_find('chess') as g \gset
select test.ok(:'g' <> '', 'two people who are not friends are matched');
select test.ok(public.game_find('chess') = :'g', 'asking again gives the same game');
select test.ok((select quick and :'p_bob' in (x_id, o_id) and :'p_alice' in (x_id, o_id) from public.game_matches where id = :'g'), 'it is their game');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.game_find('chess') = :'g', 'the one who waited gets the same game');
select test.ok(not exists (select 1 from public.messages where body like '%' || :'g' || '%'), 'no message is sent to a stranger');

-- lines
select test.expect_error(format($$select public.game_say(%L, 'my own words')$$, :'g'), 'bad_line');
select public.game_say(:'g', 'good_move');
select test.ok((select said ->> 'say' = 'good_move' and said ->> 'by' = :'p_bob' from public.game_matches where id = :'g'), 'a ready-made line is kept');
select test.expect_error(format($$select public.game_say(%L, 'haha')$$, :'g'), 'slow_down');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format($$select public.game_say(%L, 'hi')$$, :'g'), 'not_allowed');
select test.expect_error(format($$select public.game_claim(%L)$$, :'g'), 'not_allowed');

-- walking away
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.game_claim(%L)$$, :'g'), 'too_early');
reset role;
update public.game_matches set updated_at = now() - interval '3 minutes', moves = 4, turn = case when x_id = :'p_bob' then 'x' else 'o' end where id = :'g';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.game_claim(%L)$$, :'g'), 'too_early');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.game_claim(:'g');
select test.ok((select status = 'resigned' and winner = :'p_alice' from public.game_matches where id = :'g'), 'the one who stayed wins');

-- Ludo, and a search that went quiet
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_find('ludo', true);
reset role;
update public.game_queue set seen_at = now() - interval '1 minute' where profile_id = :'p_bob';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(public.game_find('ludo', true) is null, 'someone who closed the app is not matched');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.game_find('ludo') as l \gset
select test.ok((select quick and cardinality(players) = 2 and seats = array[0, 2] from public.ludo_games where id = :'l'), 'Ludo for two');
select public.game_say(:'l', 'hi');
select test.ok(public.game_find_stop() = :'l', 'stopping when a game was just found gives that game');
select test.ok(public.game_find_stop() is null, 'and nothing is left behind');
reset role;
update public.ludo_games set updated_at = now() - interval '3 minutes', moves = 1, turn = array_position(players, :'p_bob'::uuid) - 1 where id = :'l';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select public.game_claim(:'l');
select test.ok((select status = 'cancelled' and winner is null from public.ludo_games where id = :'l'), 'nobody wins a game that never started');
reset role;

-- two profiles of one account are never matched: it would show they belong together
select owner_id as one_owner from public.profile_owners where profile_id = :'p_bob' \gset
delete from public.game_queue;
insert into public.game_queue (profile_id, kind) values (:'p_alice', 'four');
update public.profile_owners set owner_id = :'one_owner', is_main = false where profile_id = :'p_alice';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(public.game_find('four', true) is null, 'never your own other profile');
reset role;
set role anon;
select test.expect_error($$select public.game_find('chess')$$, 'permission denied');
reset role;
rollback;
