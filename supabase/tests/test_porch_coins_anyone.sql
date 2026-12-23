-- 106: coins to people who aren't friends: allowed, but not past a block, a closed inbox, or again and again.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.friendships where :'p_alice' in (requester, addressee) and :'p_carol' in (requester, addressee);
delete from public.blocks where :'p_alice' in (blocker, blocked) and :'p_carol' in (blocker, blocked);
insert into public.coin_balances (profile_id, balance) values (:'p_alice', 100) on conflict (profile_id) do update set balance = 100;
delete from public.coin_balances where profile_id = :'p_carol';
update public.profiles set message_privacy = 'everyone' where id = :'p_carol';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not public.are_friends(:'p_alice', :'p_carol'), 'alice and carol are not friends');
select test.ok(public.send_coins(:'p_carol', 10, 'hello', '00000000-0000-0000-0000-000000000106') = 90, 'coins reach someone who is not a friend');
select test.ok(public.send_coins(:'p_carol', 10, 'hello', '00000000-0000-0000-0000-000000000106') = 90, 'a retry sends nothing more');
reset role;
select test.ok((select balance from public.coin_balances where profile_id = :'p_carol') = 10, 'she has them');
update public.profiles set message_privacy = 'friends' where id = :'p_carol';
set role authenticated;
select test.expect_error(format($$select public.send_coins(%L, 1, 'psst', gen_random_uuid())$$, :'p_carol'), 'coins_note_closed');
select test.ok(public.send_coins(:'p_carol', 1, '  ', gen_random_uuid()) = 89, 'without a note it still goes');
select public.send_coins(:'p_carol', 1, '', gen_random_uuid()) from generate_series(1, 3);
select test.expect_error(format($$select public.send_coins(%L, 1, '', gen_random_uuid())$$, :'p_carol'), 'rate_limited');
reset role;
delete from public.coin_ledger where profile_id = :'p_alice';
insert into public.blocks (blocker, blocked) values (:'p_carol', :'p_alice');
set role authenticated;
select test.expect_error(format($$select public.send_coins(%L, 1, '', gen_random_uuid())$$, :'p_carol'), 'coins_cant_send');
select test.expect_error($$select public.send_coins(gen_random_uuid(), 1, '', gen_random_uuid())$$, 'coins_cant_send');
reset role;
set role anon;
select test.expect_error(format($$select public.send_coins(%L, 1, '', gen_random_uuid())$$, :'p_carol'), 'permission denied');
reset role;
rollback;
