-- 098: coins on posts: they reach the author, count once, show as a total, and only the author sees who gave.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
delete from public.blocks where blocker in (:'p_alice', :'p_bob') and blocked in (:'p_alice', :'p_bob');
delete from public.friendships where requester in (:'p_alice', :'p_bob') and addressee in (:'p_alice', :'p_bob');
insert into public.posts (author_id, body, audience) values (:'p_bob', 'a gift-worthy post', 'public') returning id as post \gset
insert into public.posts (author_id, body, audience) values (:'p_bob', 'secret', 'only_me') returning id as secret \gset
insert into public.coin_balances (profile_id, balance) values (:'p_alice', 100) on conflict (profile_id) do update set balance = 100;
insert into public.coin_ledger (profile_id, amount, kind) values (:'p_alice', 100, 'given');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((public.gift_post(:post, 10, '00000000-0000-0000-0000-0000000000a1')->>'coins')::int = 10, 'the post got 10');
select public.gift_post(:post, 10, '00000000-0000-0000-0000-0000000000a1') as again \gset
select test.ok((:'again'::json->>'coins')::int = 10 and (:'again'::json->>'balance')::int = 90, 'a retry gives nothing more');
select test.ok((public.gift_post(:post, 5, gen_random_uuid())->>'mine')::int = 15, 'gifts from one person add up');
select test.ok(json_array_length(public.post_gift_info(:post)->'givers') = 0, 'others don''t see who gave');
select test.ok((public.feed_posts_with_photos(p_limit := 1, p_post := :post)->0->>'gift_coins')::int = 15, 'the feed shows the total');
select test.ok((public.my_coins()->'history'->0->>'post_id')::bigint = :post, 'the history knows the post');
select test.expect_error(format('select public.gift_post(%s, 1, gen_random_uuid())', :secret), 'not_allowed');
select test.expect_error(format('select public.post_gift_info(%s)', :secret), 'not_allowed');
select test.expect_error(format('select public.gift_post(%s, 0, gen_random_uuid())', :post), 'bad_amount');
select test.expect_error(format('select public.gift_post(%s, -5, gen_random_uuid())', :post), 'bad_amount');
select test.expect_error(format('select public.gift_post(%s, 5000, gen_random_uuid())', :post), 'not_enough_coins');
select test.expect_error('select * from public.post_gifts', 'permission denied');
select test.expect_error(format('insert into public.post_gift_totals values (%s, 999)', :secret), 'permission denied');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format('select public.gift_post(%s, 1, gen_random_uuid())', :post), 'coins_own_post');
select test.ok(public.post_gift_info(:post)->'givers'->0->>'username' = 'alice', 'the author sees who gave');
reset role;
select test.ok((select balance from public.coin_balances where profile_id = :'p_bob') >= 15, 'the author has the coins');
select test.ok((select count(*) from public.notices where profile_id = :'p_bob' and title like 'Your post got%') = 2, 'and was told, once for each gift');
delete from public.posts where id = :post;
select test.ok((select count(*) from public.coin_ledger where profile_id = :'p_alice' and kind = 'sent') = 2, 'deleting the post keeps the history');
rollback;
