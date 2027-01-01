-- All six sets should be complete and compatible with the existing renderers.
begin;
create temp table collection as
  select * from public.shop_items where pack in ('After Hours','Polar Glass','Red Silk','Jade Pond','Velvet Dusk','Signal Lab');
select test.ok((select count(*) from collection) = 30 and not exists (
  select pack from collection group by pack having
    array_agg(kind order by kind) <> array['bubble','effect','frame','name','profile']
), 'one of each item in each set');
select test.ok(not exists (select from collection where
  (kind in ('bubble','frame','effect') and coalesce(jsonb_array_length(art),0) = 0)
  or (kind = 'frame' and not exists (select from jsonb_array_elements(art) l where l ? 'm'))
  or (kind = 'name' and (style <> 'shine' or cardinality(colors) <> 6))
  or (kind = 'profile' and (style <> 'aura' or cardinality(colors) <> 2))
  or (kind = 'bubble' and exists (select from jsonb_array_elements(art) l where l ? 'm'))
), 'animated looks with still bubbles');
rollback;
