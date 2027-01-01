-- 121: the new effects are there, each with a drawing and a movement the apps know.
begin;
select test.ok((select count(*) from public.shop_items where kind = 'effect' and pack = 'Cool') = 13, '13 cool effects');
select test.ok((select count(*) from public.shop_items where kind = 'effect' and on_sale) = 40, 'and 40 effects in all');
select test.ok(not exists (select 1 from public.shop_items where kind = 'effect' and style not in ('rain','bugs','petals','stars','drift','rise','fly','hover','glide','dash','flash','drop','steed')), 'every movement is known');
select test.ok(not exists (select 1 from public.shop_items where kind = 'effect' and style in ('drift','rise','fly','hover','glide','dash','flash','drop','steed') and coalesce(jsonb_array_length(art::jsonb), 0) = 0), 'and has its drawing');
select test.ok((select array_agg(distinct (l->>'g')::int order by (l->>'g')::int)
  from public.shop_items, jsonb_array_elements(art) l where id = 'vermilionsteed' and style = 'steed')
  = array[0,1,2,3,4,5,6,7,8,9,10], 'the steed has all eleven animation groups');
rollback;
