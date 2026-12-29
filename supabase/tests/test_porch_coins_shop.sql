-- 109: the coin shop: one welcome gift for an account, nothing for free, nothing paid twice, looks only from what you own.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.friendships where requester in (:'p_alice', :'p_bob', :'p_carol') and addressee in (:'p_alice', :'p_bob', :'p_carol');
delete from public.blocks where blocker in (:'p_alice', :'p_bob') and blocked in (:'p_alice', :'p_bob');
insert into public.friendships (requester, addressee, status) values (:'p_alice', :'p_bob', 'accepted');
delete from public.coin_balances where profile_id in (:'p_alice', :'p_bob');
insert into public.chats (kind, name) values ('group', 'shop test') returning id as chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'chat', :'p_alice'), (:'chat', :'p_bob');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((public.my_shop()->>'welcome')::boolean, 'a welcome gift is waiting');
select test.expect_error($$select public.buy_shop_item('sunrise', 60, null, gen_random_uuid())$$, 'not_enough_coins');
select test.ok(json_array_length(public.my_shop()->'items') = 159 and not exists (select 1 from public.shop_owned), 'nothing is yours without paying');
select test.ok(public.claim_welcome_coins() = 100, 'the welcome gift is 100');
select test.expect_error('select public.claim_welcome_coins()', 'welcome_taken');
select test.ok(not (public.my_shop()->>'welcome')::boolean, 'and only once');
select test.expect_error('select * from public.coin_welcome', 'permission denied');
select test.expect_error($$select public.wear_shop_item('frame', 'sunrise')$$, 'shop_not_yours');
select test.expect_error($$select public.buy_shop_item('sunrise', 1, null, gen_random_uuid())$$, 'shop_price_changed');
select test.expect_error($$select public.buy_shop_item('nothing', 1, null, gen_random_uuid())$$, 'shop_gone');
select test.ok((public.buy_shop_item('sunrise', 60, null, '00000000-0000-0000-0000-000000000109')->>'balance')::int = 40, 'bought');
select test.ok((public.buy_shop_item('sunrise', 60, null, '00000000-0000-0000-0000-000000000109')->>'balance')::int = 40, 'a retry pays nothing more');
select test.expect_error($$select public.buy_shop_item('sunrise', 60, null, gen_random_uuid())$$, 'shop_has_it');
select test.ok((select wears->>'frame' from public.profile_looks where profile_id = :'p_alice') = 'sunrise', 'and worn at once');
select test.ok(public.my_coins()->'history'->0->>'kind' = 'spent' and public.my_coins()->'history'->0->>'note' = 'Sunrise', 'it is in the history');
select test.expect_error($$select public.wear_shop_item('name', 'sunrise')$$, 'shop_not_yours');
select public.wear_shop_item('frame', null);
select test.ok((select wears from public.profile_looks where profile_id = :'p_alice') = '{}', 'taken off');
select test.expect_error(format($$update public.profile_looks set wears = '{"frame": "nakshi"}' where profile_id = %L$$, :'p_alice'), 'permission denied');
select test.expect_error(format($$insert into public.shop_owned (profile_id, item_id) values (%L, 'nakshi')$$, :'p_alice'), 'permission denied');
select test.expect_error($$update public.shop_items set price = 1$$, 'permission denied');
select test.expect_error($$select public.owner_shop_item('nakshi', 1, true)$$, 'not_allowed');
-- free things (122): no coins, nothing in the ledger
reset role; create temp table before_free as select (select balance from public.coin_balances where profile_id = :'p_alice') b, (select count(*) from public.coin_ledger) n; grant select on before_free to authenticated; set role authenticated;
select test.expect_error($$select public.buy_shop_item('palestine', 1, null, gen_random_uuid())$$, 'shop_price_changed');
select public.buy_shop_item('palestine', 0, null, gen_random_uuid());
select public.buy_shop_item('palestine', 0, null, gen_random_uuid());
select test.ok((select wears->>'frame' from public.profile_looks where profile_id = :'p_alice') = 'palestine', 'the free frame is worn at once, and asking twice is fine');
reset role; select test.ok((select b = (select balance from public.coin_balances where profile_id = :'p_alice') and n = (select count(*) from public.coin_ledger) from before_free), 'and it moved no coins');
select test.expect_error($$update public.shop_items set price = -1 where id = 'palestine'$$, 'shop_items_price_check');
set role authenticated; select public.wear_shop_item('frame', null);
-- themes
select test.expect_error(format($$select public.set_chat_theme(%L, 'monsoon')$$, :'chat'), 'shop_not_yours');
select public.set_chat_theme(:'chat', 'ocean');
select test.ok((select theme from public.chats where id = :'chat') = 'ocean', 'the free themes stay free');
reset role; update public.coin_balances set balance = 200 where profile_id = :'p_alice'; set role authenticated;
select public.buy_shop_item('teagarden', 50, null, gen_random_uuid());
select public.set_chat_theme(:'chat', 'teagarden');
select test.ok((select theme from public.chats where id = :'chat') = 'teagarden', 'a bought theme works');
-- gifts
select test.expect_error(format($$select public.buy_shop_item('sky', 60, %L, gen_random_uuid())$$, :'p_carol'), 'shop_friends_only');
select public.buy_shop_item('sky', 60, :'p_bob', gen_random_uuid());
select test.expect_error(format($$select public.buy_shop_item('sky', 60, %L, gen_random_uuid())$$, :'p_bob'), 'shop_has_it');
select test.ok((public.my_shop()->>'balance')::int = 90, 'the giver paid once');
select test.ok((select count(*) from public.shop_owned where profile_id = :'p_bob') = 0, 'nobody sees what someone else owns');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format($$select public.set_chat_theme(%L, 'monsoon')$$, :'chat'), 'shop_not_yours');
select public.wear_shop_item('name', 'sky');
select test.expect_error($$select public.wear_shop_item('theme', null)$$, 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select wears->>'name' from public.profile_looks where profile_id = :'p_bob') = 'sky', 'others see what you wear');
-- the owner
select set_config('request.jwt.claim.sub', :'owner', false);
select test.expect_error($$select public.owner_shop_item('nakshi', -1, true)$$, 'bad_amount');
select public.owner_shop_item('sunrise', 90, false);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not exists (select 1 from json_array_elements(public.my_shop()->'items') x where x->>'id' = 'sunrise'), 'hidden things leave the shop');
select test.expect_error($$select public.buy_shop_item('sunrise', 90, null, gen_random_uuid())$$, 'shop_gone');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.wear_shop_item('frame', 'sunrise');
reset role;
select test.ok((select count(*) from public.notices where profile_id = :'p_bob' and title = 'You got a gift') = 1, 'the friend was told');
select test.ok((select count(*) from public.audit_log where action = 'shop.changed') = 1, 'the owner''s change is in the log');
reset role;
select test.ok((select count(*) from public.shop_items where kind = 'frame' and jsonb_typeof(art) = 'array') = 48
  and not exists (select from public.shop_items, jsonb_array_elements(art) l where not (l ? 'd') or not (l ? 'f' or l ? 's')), 'frames come with their drawings (111, 114)');
select test.ok((select count(distinct pack) from public.shop_items where kind <> 'bubble') = 13 and (public.my_shop()->'items'->0)::jsonb ? 'pack', 'collections (115)');
select test.ok(not exists (select from public.shop_items where kind = 'effect' and style in ('drift', 'rise', 'fly', 'hover') and art is null), 'effects that need a drawing have one');
rollback;
