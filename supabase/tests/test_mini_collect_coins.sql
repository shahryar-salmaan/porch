-- 190: collecting coins: once a day, quests by week and once, for an account and not a profile.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
create temp table t_who as select p.id, row_number() over (order by p.username) as n from public.profiles p
  where p.id not in (:'p_bob', :'p_alice') and not p.is_bot and not exists (select 1 from public.profile_owners o where o.profile_id = p.id and o.owner_id = :'bob') limit 3;
delete from public.follows where follower = :'p_bob' or followee = :'p_bob';
delete from public.comments where author_id = :'p_bob';
delete from public.game_matches where x_id = :'p_bob' or o_id = :'p_bob';
delete from public.ludo_games where players @> array[:'p_bob'::uuid];
delete from public.posts where author_id = :'p_bob';
update public.profiles set avatar_url = null where id = :'p_bob';
create function pg_temp.q(g text) returns json language sql as $$ select x from json_array_elements(public.my_quests()->'quests') x where x->>'goal' = g $$;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(json_array_length(public.my_quests()->'quests') = 7, 'seven to begin with');
select test.ok((pg_temp.q('talk')->>'title') = 'Talk with 3 friends', 'the words say the number');
select (pg_temp.q('daily')->>'id')::bigint as daily, (pg_temp.q('play')->>'id')::bigint as play, (pg_temp.q('picture')->>'id')::bigint as picture, (pg_temp.q('follow')->>'id')::bigint as follow \gset
select coalesce((public.my_coins()->>'balance')::bigint, 0) as had \gset
select test.ok((public.my_coins()->>'today')::int = 5, 'today waits');
select test.ok(public.claim_quest(:daily) = :had + 5, 'five for today');
select test.expect_error(format('select public.claim_quest(%s)', :daily), 'quest_collected');
select test.ok(public.my_coins()->>'today' is null and (pg_temp.q('daily')->>'collected')::boolean, 'collected until tomorrow');
select test.ok(public.my_coins()->'history'->0->>'note' = 'Today''s coins' and public.my_coins()->'history'->0->>'kind' = 'given', 'a line in the history');
select test.expect_error(format('select public.claim_quest(%s)', :play), 'quest_not_yet');
select test.ok((public.my_coins()->>'balance')::bigint = :had + 5, 'nothing came of trying');
select test.expect_error('select 1 from public.quest_done', 'permission denied');
select test.expect_error('select 1 from public.quests', 'permission denied');
reset role;
-- games: a finished one counts for both, a given up one and the same person twice don't
insert into public.game_matches (kind, x_id, o_id, board, turn, status)
  select 'tictactoe', :'p_bob', id, '.........', 'x', 'draw' from t_who union all select 'tictactoe', id, :'p_bob', '.........', 'x', 'won' from t_who where n = 1
  union all select 'tictactoe', :'p_bob', :'p_alice', '.........', 'x', 'resigned';
set role authenticated;
select test.ok((pg_temp.q('play')->>'done')::int = 3, 'three different people');
select test.ok(public.claim_quest(:play) = :had + 25, 'the week''s coins');
reset role;
-- a new week, and a day later
update public.quest_done set period = period - 7 where owner_id = :'bob';
set role authenticated;
select test.ok(not (pg_temp.q('play')->>'collected')::boolean and (public.my_coins()->>'today')::int = 5, 'again next week, again tomorrow');
reset role;
-- once: a picture; then it leaves the list, also for the same person's other profile
update public.profiles set avatar_url = 'https://a.supabase.co/storage/v1/object/public/photos/x/1.jpg' where id = :'p_bob';
set role authenticated;
select public.claim_quest(:picture);
select test.ok(pg_temp.q('picture') is null, 'done once, gone from the list');
select test.expect_error(format('select public.claim_quest(%s)', :picture), 'quest_collected');
reset role;
-- talking: both have to write, and only friends count
insert into public.follows (follower, followee, status) values (:'p_bob', :'p_alice', 'accepted'), (:'p_alice', :'p_bob', 'accepted') on conflict do nothing;
delete from public.messages where sender_id in (:'p_bob', :'p_alice');
set role authenticated;
select public.start_direct_chat(:'p_alice') as chat \gset
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_bob', 'hi');
select test.ok((pg_temp.q('talk')->>'done')::int = 0, 'writing alone isn''t talking');
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_alice', 'hi you');
select test.ok((pg_temp.q('talk')->>'done')::int = 1, 'both wrote');
select test.expect_error('select public.owner_quests()', 'not_allowed');
select test.expect_error($$select public.owner_save_quest(null, 'post', 'week', 2, 500, '', true, null)$$, 'not_allowed');
reset role;
delete from public.staff_roles where role = 'owner' or owner_id = :'alice';
insert into public.staff_roles (owner_id, role) values (:'alice', 'owner');
set role authenticated;
select public.owner_save_quest(null, 'post', 'week', 2, 15, '  ', true, now() + interval '3 days') as mine \gset
select test.ok((select x->>'words' from json_array_elements(public.owner_quests()->'quests') x where x->>'id' = :'mine') = 'Write 2 posts', 'a new quest');
select test.expect_error($$select public.owner_save_quest(null, 'picture', 'week', 1, 15, '', true, null)$$, 'quest_once');
select test.expect_error($$select public.owner_save_quest(null, 'post', 'week', 2, 5000, '', true, null)$$, 'quest_coins');
select public.owner_save_quest(:mine, 'post', 'week', 2, 15, 'Two posts, please', false, null);
select test.ok((public.owner_quests()->>'people_week')::int >= 1, 'totals for the owner');
select test.ok(not exists (select 1 from json_array_elements(public.my_quests()->'quests') x where x->>'id' = :'mine'), 'switched off: nobody sees it');
select test.expect_error(format('select public.claim_quest(%s)', :mine), 'quest_over');
reset role;
update public.broadcasts set created_at = now() - interval '1 hour';
set role authenticated;
-- a gift to everybody
select test.expect_error($$select public.owner_gift('Happy New Year', 'Something for you', 200000, 48)$$, 'gift_coins');
select test.ok(public.owner_gift('Happy New Year', 'Something for you', 500, 48) >= 2, 'everybody is told');
select test.expect_error($$select public.owner_gift('Happy New Year', 'Something for you', 500, 48)$$, 'broadcast_too_soon');
select set_config('request.jwt.claim.sub', :'bob', false);
select (pg_temp.q('gift')->>'id')::bigint as gift, (public.my_coins()->>'balance')::bigint as had \gset
select test.ok(pg_temp.q('gift')->>'title' = 'Happy New Year' and (public.my_coins()->>'today')::int = 505, 'it waits, beside today''s');
select test.ok(public.claim_quest(:gift) = :had + 500, 'claimed');
select test.expect_error(format('select public.claim_quest(%s)', :gift), 'quest_collected');
select test.expect_error('select public.owner_coin_supply()', 'not_allowed');
select test.expect_error('select public.owner_coin_people()', 'not_allowed');
select test.expect_error($$select public.owner_gift('a', 'b', 5, 5)$$, 'not_allowed');
reset role;
-- an account made after the gift gets nothing; neither does anybody once it is over
update auth.users set created_at = now() + interval '1 minute' where id = :'alice';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(pg_temp.q('gift') is null, 'not for accounts made for it');
select test.expect_error(format('select public.claim_quest(%s)', :gift), 'quest_over');
select public.owner_end_gift(:gift);
reset role;
update auth.users set created_at = now() - interval '9 days' where id = :'alice';
set role authenticated;
select test.expect_error(format('select public.claim_quest(%s)', :gift), 'quest_over');
-- the owner's numbers
select public.owner_coin_supply() as supply \gset
select test.ok((select sum((g->>'people')::int) from json_array_elements(:'supply'::json->'groups') g) = (:'supply'::json->>'people')::int, 'everybody is in one group');
select test.ok(json_array_length(:'supply'::json->'weeks') = 8 and (:'supply'::json->'month'->>'gifts')::int = 500, 'weeks, and where coins came from');
select test.ok((select bool_and(c <= coalesce(before, c)) and count(*) > 1 from (select (x->>'coins')::bigint as c, lag((x->>'coins')::bigint) over (order by o) as before from json_array_elements(public.owner_coin_people()) with ordinality a(x, o)) t), 'most first');
select test.ok((select bool_and(c >= coalesce(before, c)) from (select (x->>'coins')::bigint as c, lag((x->>'coins')::bigint) over (order by o) as before from json_array_elements(public.owner_coin_people(0, true)) with ordinality a(x, o)) t), 'fewest first');
select test.ok(public.owner_coin_people()->1->>'id' = public.owner_coin_people(1)->0->>'id' and json_array_length(public.owner_coin_people(100000)) = 0, 'the next ones');
reset role;
insert into porch_private.rules (key, value) values ('coins.quests', 0) on conflict (key) do update set value = 0;
set role authenticated;
select test.ok(not (public.my_quests()->>'on')::boolean and public.my_coins()->>'today' is null, 'the switch closes it all');
select test.expect_error(format('select public.claim_quest(%s)', :daily), 'quest_over');
rollback;
select 'ALL TESTS PASSED (collecting coins)' as result;
