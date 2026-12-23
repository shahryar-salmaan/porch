-- 097: Porch coins: only the owner makes them, only friends get them, nothing is lost, doubled or below zero.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.friendships where requester in (:'p_alice', :'p_bob', :'p_carol') and addressee in (:'p_alice', :'p_bob', :'p_carol');
delete from public.blocks where blocker in (:'p_alice', :'p_bob') and blocked in (:'p_alice', :'p_bob');
insert into public.friendships (requester, addressee, status) values (:'p_alice', :'p_bob', 'accepted');
select public.are_friends(:'p_alice', :'p_bob') as friends \gset
select test.ok(:'friends', 'alice and bob are friends');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select public.me() as me_a \gset
select test.ok(:'me_a' = :'p_alice', 'alice is using her profile');
select test.expect_error(format($$select public.owner_give_coins(%L, 5, '', gen_random_uuid())$$, :'p_alice'), 'not_allowed');
select test.expect_error($$select public.owner_coin_totals()$$, 'not_allowed');
select test.expect_error(format($$select public.owner_coins_of(%L)$$, :'p_alice'), 'not_allowed');
select test.expect_error(format($$insert into public.coin_balances values (%L, 999)$$, :'p_alice'), 'permission denied');
select test.expect_error(format($$insert into public.coin_ledger (profile_id, amount, kind) values (%L, 999, 'given')$$, :'p_alice'), 'permission denied');
select test.expect_error(format($$select porch_private.coin_move(%L, 9, 'given', null, '', null)$$, :'p_alice'), 'permission denied');
select test.expect_error(format($$select public.send_coins(%L, 1, '', gen_random_uuid())$$, :'p_bob'), 'not_enough_coins');
select set_config('request.jwt.claim.sub', :'owner', false);
select public.owner_give_coins(:'p_alice', 100, 'welcome', '00000000-0000-0000-0000-000000000097');
select public.owner_give_coins(:'p_alice', 100, 'welcome', '00000000-0000-0000-0000-000000000097');   -- a retry
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((public.my_coins()->>'balance')::int = 100, 'a gift counts once, even when tried twice');
select test.ok(public.send_coins(:'p_bob', 30, 'tea', '00000000-0000-0000-0000-000000000098') = 70, 'sent');
select test.ok(public.send_coins(:'p_bob', 30, 'tea', '00000000-0000-0000-0000-000000000098') = 70, 'a retry sends nothing more');
select test.expect_error(format($$select public.send_coins(%L, 71, '', gen_random_uuid())$$, :'p_bob'), 'not_enough_coins');
select test.expect_error(format($$select public.send_coins(%L, -5, '', gen_random_uuid())$$, :'p_bob'), 'bad_amount');
select test.expect_error(format($$select public.send_coins(%L, 5, '', gen_random_uuid())$$, :'p_carol'), 'coins_friends_only');
select test.expect_error(format($$select public.send_coins(%L, 5, '', gen_random_uuid())$$, :'p_alice'), 'coins_friends_only');
select test.ok((select count(*) from public.coin_ledger where profile_id = :'p_bob') = 0, 'nobody sees another person''s coins');
select test.ok((select count(*) from public.coin_balances) = 1, 'only her own balance');
select set_config('request.jwt.claim.sub', :'owner', false);
select test.expect_error(format($$select public.owner_give_coins(%L, -31, '', gen_random_uuid())$$, :'p_bob'), 'not_enough_coins');
select test.ok((public.owner_coin_totals()->>'coins')::int = 100, 'sending makes no new coins');
select test.ok(public.owner_coins_of(:'p_bob') = 30 and public.owner_coins_of(:'p_carol') = 0, 'the owner sees how many someone has');
select public.me() as p_owner \gset
select public.owner_give_coins(:'p_owner', 50, '', gen_random_uuid());
select public.owner_give_coins(:'p_owner', -50, '', gen_random_uuid());
select test.ok(public.owner_coins_of(:'p_owner') = 0, 'the owner can add coins to themselves and take them away');
reset role;
select test.ok((select balance from public.coin_balances where profile_id = :'p_bob') = 30, 'bob got them');
select test.ok(not exists (select 1 from public.coin_balances b where balance <> (select coalesce(sum(amount), 0) from public.coin_ledger l where l.profile_id = b.profile_id)), 'every balance equals its history');
select test.ok((select count(*) from public.audit_log where action = 'coins.given' and target_profile = :'p_alice') = 1, 'the gift is logged');
rollback;
