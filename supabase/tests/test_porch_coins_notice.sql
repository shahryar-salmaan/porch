-- 108: coin notices say who sent them, the Porch team stays the Porch team, and gifts point to the post.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as carol, p.id as p_carol from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'carol' \gset
delete from public.blocks where :'p_alice' in (blocker, blocked) and :'p_carol' in (blocker, blocked);
insert into public.coin_balances (profile_id, balance) values (:'p_alice', 100) on conflict (profile_id) do update set balance = 100;
insert into public.posts (author_id, body, audience) values (:'p_carol', 'Evening at the lake', 'public') returning id as post \gset
delete from public.notifications where user_id = :'p_carol';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select public.send_coins(:'p_carol', 10, '', gen_random_uuid());
select public.gift_post(:post, 5, gen_random_uuid());
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from public.notifications f join public.notices n on n.id = f.notice_id where f.user_id = :'p_carol' and n.kind = 'coins' and f.actor_id = :'p_alice' and f.kind = 'notice') = 2, 'both say who sent them');
select test.ok((select count(*) from public.notifications where user_id = :'p_carol' and post_id = :post) = 1, 'the gift points to the post');
select test.expect_error(format($$select porch_private.coin_notice(%L, null, null, 'You got 9 Porch coins', 'x')$$, :'p_carol'), 'permission denied');
reset role;
select porch_private.coin_notice(:'p_carol', null, null, 'You got 7 Porch coins', 'A gift from the Porch team.');
select test.ok((select f.actor_id from public.notifications f join public.notices n on n.id = f.notice_id where n.title = 'You got 7 Porch coins') = :'p_carol', 'a gift from the team names no staff member');
rollback;
