-- 138: chat bubbles: bought like everything else, worn beside the rest, and each one can be drawn.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as bob from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'bob' \gset
insert into public.coin_balances (profile_id, balance) values (:'p_alice', 1000) on conflict (profile_id) do update set balance = 1000;
select test.ok((select count(*) from public.shop_items where kind = 'bubble') = 17, '17 bubbles');
select test.ok(not exists (select from public.shop_items where kind = 'bubble' and (cardinality(colors) <> 4
  or style !~ '^\d+ \d+ \d+ \d+ \d+(\|<?[tb][lr] \d+ -?\d+ -?\d+)+$'
  or (select max(coalesce((l->>'g')::int, 0)) + 1 from jsonb_array_elements(art) l) <> regexp_count(style, '\|'))), 'room, places and drawings fit together');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error($$select public.wear_shop_item('bubble', 'panda')$$, 'shop_not_yours');
select public.wear_shop_item('frame', null);
select public.buy_from_shop('panda', 260, null, gen_random_uuid());
select test.ok((select wears->>'bubble' from public.profile_looks where profile_id = :'p_alice') = 'panda', 'bought and worn at once');
select test.expect_error($$select public.wear_shop_item('frame', 'panda')$$, 'shop_not_yours');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select wears->>'bubble' from public.profile_looks where profile_id = :'p_alice') = 'panda', 'others see it');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.wear_shop_item('bubble', null);
select test.ok(not (select wears ? 'bubble' from public.profile_looks where profile_id = :'p_alice'), 'taken off');
rollback;
