-- 121: the new effects are there, each with a drawing and a movement the apps know.
begin;
select test.ok((select count(*) from public.shop_items where kind = 'effect' and pack = 'Cool') = 13, '13 cool effects');
select test.ok((select count(*) from public.shop_items where kind = 'effect' and on_sale) = 33, 'and 33 effects in all');
select test.ok(not exists (select 1 from public.shop_items where kind = 'effect' and style not in ('rain','bugs','petals','stars','drift','rise','fly','hover','glide','dash','flash','drop')), 'every movement is known');
select test.ok(not exists (select 1 from public.shop_items where kind = 'effect' and style in ('drift','rise','fly','hover','glide','dash','flash','drop') and coalesce(jsonb_array_length(art::jsonb), 0) = 0), 'and has its drawing');
rollback;
