-- 123: the light shop is the same shop, without the drawings the app already has.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
delete from public.coin_balances where profile_id = :'p_alice';
delete from public.shop_owned where profile_id = :'p_alice';
insert into public.coin_balances (profile_id, balance) values (:'p_alice', 100);
create temp table t_keys as select array_agg(art_key) as k from public.shop_items where art is not null;
grant select on t_keys to authenticated;
select test.ok(not exists (select from public.shop_items where (art is null) <> (art_key is null)), 'every drawing has a key');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
create temp view t_full as select (x::jsonb) - 'art_key' as i from json_array_elements(public.my_shop()->'items') x;
select test.ok((select jsonb_agg(i order by i->>'id') from t_full) = (select jsonb_agg(x::jsonb - 'art_key' order by x->>'id') from json_array_elements(public.my_shop_light()->'items') x), 'nothing known: the same as before');
select test.ok((select jsonb_agg(i - 'art' order by i->>'id') from t_full)
  = (select jsonb_agg(x::jsonb - 'art_key' - 'art' order by x->>'id') from json_array_elements(public.my_shop_light((select k from t_keys))->'items') x), 'all known: the same things');
select test.ok(length(public.my_shop_light((select k from t_keys))::text) < 45000 and not exists (select from json_array_elements(public.my_shop_light((select k from t_keys))->'items') x where json_typeof(x->'art') <> 'null'), 'all known: no drawings, far smaller');
select test.ok((select count(*) from json_array_elements(public.my_shop_light((select k[2:] from t_keys))->'items') x where json_typeof(x->'art') = 'array') >= 1, 'a missing one comes along');
select test.ok(json_array_length(public.my_shop_light(null)->'items') = json_array_length(public.my_shop()->'items'), 'null is like nothing known');
select test.expect_error($$select public.buy_from_shop('sunrise', 1, null, gen_random_uuid())$$, 'shop_price_changed');
select public.buy_from_shop('sunrise', 60, null, '00000000-0000-0000-0000-000000000123');
select public.buy_from_shop('sunrise', 60, null, '00000000-0000-0000-0000-000000000123');
select test.ok((public.my_shop_light()->>'balance')::int = 40 and public.my_shop_light()->'wears'->>'frame' = 'sunrise', 'bought once, a retry pays nothing more');
reset role;
set role anon;
select test.expect_error('select public.my_shop_light()', 'permission denied');
select test.expect_error($$select public.buy_from_shop('sunrise', 60, null, gen_random_uuid())$$, 'permission denied');
reset role;
rollback;
