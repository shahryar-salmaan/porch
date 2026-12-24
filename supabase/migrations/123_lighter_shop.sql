-- 123: the shop sends a drawing only once to each phone or browser. my_shop() sends all of them every time (230 KB, and
-- more with every collection), also after each purchase and when choosing a chat theme. Now each drawing has a short
-- key that changes with it: the apps say which keys they already have, and those drawings stay out of the answer.
-- Apps from before this update go on as they were. Safe to run more than once.
alter table public.shop_items add column if not exists art_key text generated always as (left(md5(art::text), 10)) stored;

create or replace function public.my_shop_light(p_have text[] default '{}')
returns json language sql stable security definer set search_path = public as $$
  with me as materialized (select public.me() as id, public.staff_role() = 'owner' as owner)
  select json_build_object(
    'balance', coalesce((select balance from public.coin_balances where profile_id = (select id from me)), 0),
    'welcome', exists (select 1 from public.profile_owners o join public.profiles p on p.id = o.profile_id
                        where o.profile_id = (select id from me) and not p.is_bot
                          and not exists (select 1 from public.coin_welcome w where w.owner_id = o.owner_id)),
    'wears', coalesce((select wears from public.profile_looks where profile_id = (select id from me)), '{}'),
    'items', coalesce((select json_agg(x order by x.kind, x.sort, x.id) from (
      select i.id, i.kind, i.name, i.price, i.style, i.colors, i.art_key,
             case when i.art_key = any (coalesce(p_have[1:2000], '{}')) then null else i.art end as art,
             i.pack, i.on_sale, i.sort, o.item_id is not null as owned
        from public.shop_items i left join public.shop_owned o on o.item_id = i.id and o.profile_id = (select id from me)
       where i.on_sale or o.item_id is not null or (select owner from me)) x), '[]'));
$$;
revoke all on function public.my_shop_light(text[]) from public, anon;
grant execute on function public.my_shop_light(text[]) to authenticated;

-- Buying without getting the whole shop back; every rule is in buy_shop_item.
create or replace function public.buy_from_shop(p_item text, p_price bigint, p_to uuid, p_request uuid)
returns void language plpgsql set search_path = public as $$
begin
  perform public.buy_shop_item(p_item, p_price, p_to, p_request);
end;
$$;
revoke all on function public.buy_from_shop(text, bigint, uuid, uuid) from public, anon;
grant execute on function public.buy_from_shop(text, bigint, uuid, uuid) to authenticated;
notify pgrst, 'reload schema';
