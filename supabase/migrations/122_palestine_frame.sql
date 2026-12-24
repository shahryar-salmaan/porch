-- 122: a picture frame with the flag of Palestine, free for everyone who wants to show support. For that the shop can now have free things
-- (price 0): they take no coins and leave no row in the coin ledger. Everything else about buying stays the same.
-- Made by supabase/tools/shop_frames.py (--palestine). Safe to run more than once.
alter table public.shop_items drop constraint if exists shop_items_price_check;
alter table public.shop_items add constraint shop_items_price_check check (price between 0 and 1000000);

create or replace function public.buy_shop_item(p_item text, p_price bigint, p_to uuid, p_request uuid)
returns json language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_for uuid := coalesce(p_to, public.me()); i public.shop_items; v_name text;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_request is null then raise exception 'bad_amount'; end if;
  -- one purchase at a time from one profile, so a retry can't pay twice
  insert into public.coin_balances (profile_id) values (v_me) on conflict do nothing;
  perform 1 from public.coin_balances where profile_id = v_me for update;
  if exists (select 1 from public.coin_ledger where profile_id = v_me and request_id = p_request) then return public.my_shop(); end if;
  select * into i from public.shop_items where id = p_item for share;
  if i.id is null or not i.on_sale then raise exception 'shop_gone'; end if;
  if p_price is distinct from i.price then raise exception 'shop_price_changed'; end if;
  if v_for <> v_me and (not public.are_friends(v_me, v_for)
     or exists (select 1 from public.profiles where id = v_for and is_bot)) then raise exception 'shop_friends_only'; end if;
  -- a free thing leaves no row in the ledger, so asking again for one you have is simply fine
  if i.price = 0 and v_for = v_me and exists (select 1 from public.shop_owned where profile_id = v_me and item_id = i.id) then return public.my_shop(); end if;
  insert into public.shop_owned (profile_id, item_id, gift_from) values (v_for, i.id, nullif(v_me, v_for)) on conflict do nothing;
  if not found then raise exception 'shop_has_it'; end if;
  if i.price > 0 then perform porch_private.coin_move(v_me, -i.price, 'spent', nullif(v_for, v_me), i.name, p_request); end if;
  if v_for = v_me then
    if i.kind <> 'theme' then perform public.wear_shop_item(i.kind, i.id); end if;
  else
    select display_name into v_name from public.profiles where id = v_me;
    perform porch_private.coin_notice(v_for, v_me, null, 'You got a gift',
      v_name || ' gave you the ' || i.name || case i.kind when 'frame' then ' picture frame' when 'font' then ' name font' when 'name' then ' name colour'
          when 'profile' then ' profile theme' when 'effect' then ' cover effect' else ' chat theme' end
        || '. You''ll find it in the shop.');
  end if;
  return public.my_shop();
end;
$$;
revoke all on function public.buy_shop_item(text, bigint, uuid, uuid) from public, anon;
grant execute on function public.buy_shop_item(text, bigint, uuid, uuid) to authenticated;

create or replace function public.owner_shop_item(p_item text, p_price bigint, p_on_sale boolean)
returns void language plpgsql security definer set search_path = public as $$
declare i public.shop_items;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_price is null or p_price < 0 or p_price > 1000000 or p_on_sale is null then raise exception 'bad_amount'; end if;
  select * into i from public.shop_items where id = p_item for update;
  if i.id is null then raise exception 'shop_gone'; end if;
  if i.price = p_price and i.on_sale = p_on_sale then return; end if;
  update public.shop_items set price = p_price, on_sale = p_on_sale where id = p_item;
  perform public.audit('shop.changed', null, jsonb_build_object('item', i.name, 'amount', p_price, 'was', i.price, 'on_sale', p_on_sale));
end;
$$;
revoke all on function public.owner_shop_item(text, bigint, boolean) from public, anon;
grant execute on function public.owner_shop_item(text, bigint, boolean) to authenticated;

insert into public.shop_items (id, kind, name, price, style, colors, sort, pack) values ('palestine', 'frame', 'Palestine', 0, 'ring', '{#0B9A54,#E5322D}', -600, 'Palestine') on conflict (id) do nothing;
update public.shop_items set art = '[{"d":"M67 68.2L68.1 68.7L69.3 69.1L70.4 69.6L71.6 69.9L72.8 70.2L74 70.3L75.2 70.3L76.4 70L77.7 69.6L78.9 69.1L80.2 68.7L81.5 68.4L82.7 68.2L83.9 68L85.1 68L86.3 68.3L87.5 68.6L88.6 69.1L89.8 69.7L90.9 70.4L92 71.2L93.1 71.9L94.2 72.6L95.4 73.2L96.5 73.6L97.7 73.9L95.2 94.2L94 93.9L92.9 93.4L91.8 92.8L90.6 92.2L89.5 91.4L88.4 90.7L87.3 90L86.1 89.4L85 88.8L83.8 88.5L82.6 88.3L81.4 88.2L80.2 88.4L79 88.7L77.7 89L76.5 89.4L75.2 89.9L73.9 90.3L72.7 90.5L71.5 90.6L70.3 90.4L69.1 90.2L68 89.8L66.8 89.3L65.6 89L64.5 88.5z","f":"#FFFFFF","s":"#AEB6BF","w":2.08,"m":"sway","q":[63,95],"p":0},{"d":"M67 68.2L68.1 68.7L69.3 69.1L70.4 69.6L71.6 69.9L72.8 70.2L74 70.3L75.2 70.3L76.4 70L77.7 69.6L78.9 69.1L80.2 68.7L81.5 68.4L82.7 68.2L83.9 68L85.1 68L86.3 68.3L87.5 68.6L88.6 69.1L89.8 69.7L90.9 70.4L92 71.2L93.1 71.9L94.2 72.6L95.4 73.2L96.5 73.6L97.7 73.9L95.2 94.2L94 93.9L92.9 93.4L91.8 92.8L90.6 92.2L89.5 91.4L88.4 90.7L87.3 90L86.1 89.4L85 88.8L83.8 88.5L82.6 88.3L81.4 88.2L80.2 88.4L79 88.7L77.7 89L76.5 89.4L75.2 89.9L73.9 90.3L72.7 90.5L71.5 90.6L70.3 90.4L69.1 90.2L68 89.8L66.8 89.3L65.6 89L64.5 88.5z","f":"#FFFFFF","s":"#FFFFFF","w":1.44,"m":"sway","q":[63,95],"p":0},{"d":"M67 68.2L68.1 68.7L69.3 69.1L70.4 69.6L71.6 69.9L72.8 70.2L74 70.3L75.2 70.3L76.4 70L77.7 69.6L78.9 69.1L80.2 68.7L81.5 68.4L82.7 68.2L83.9 68L85.1 68L86.3 68.3L87.5 68.6L88.6 69.1L89.8 69.7L90.9 70.4L92 71.2L93.1 71.9L94.2 72.6L95.4 73.2L96.5 73.6L97.7 73.9L96.9 80.7L95.7 80.4L94.6 79.9L93.4 79.3L92.3 78.7L91.2 77.9L90.1 77.2L88.9 76.5L87.8 75.9L86.7 75.3L85.5 75L84.3 74.8L83.1 74.7L81.9 74.9L80.6 75.2L79.4 75.5L78.1 75.9L76.9 76.4L75.6 76.8L74.4 77L73.1 77.1L72 76.9L70.8 76.7L69.6 76.3L68.5 75.8L67.3 75.5L66.1 75z","f":"#1A1A1D","m":"sway","q":[63,95],"p":0},{"d":"M65.3 81.7L66.5 82.2L67.6 82.6L68.8 83L69.9 83.4L71.1 83.7L72.3 83.8L73.5 83.8L74.8 83.5L76 83.1L77.3 82.6L78.6 82.2L79.8 81.9L81 81.7L82.3 81.5L83.5 81.5L84.7 81.8L85.8 82.1L87 82.6L88.1 83.2L89.2 83.9L90.3 84.6L91.5 85.4L92.6 86.1L93.7 86.7L94.9 87.1L96 87.4L95.2 94.2L94 93.9L92.9 93.4L91.8 92.8L90.6 92.2L89.5 91.4L88.4 90.7L87.3 90L86.1 89.4L85 88.8L83.8 88.5L82.6 88.3L81.4 88.2L80.2 88.4L79 88.7L77.7 89L76.5 89.4L75.2 89.9L73.9 90.3L72.7 90.5L71.5 90.6L70.3 90.4L69.1 90.2L68 89.8L66.8 89.3L65.6 89L64.5 88.5z","f":"#0A9B52","m":"sway","q":[63,95],"p":0},{"d":"M67 68.2L68 69.7L69 71.1L70 72.6L70.9 74L72 75.2L73.1 76.4L74.1 77.4L75.2 78.2L76.2 78.8L77.4 79.4L77.4 79.4L76 80.9L74.7 82.2L73.3 83.4L72.1 84.5L70.7 85.4L69.5 86.1L68.3 86.7L67 87.3L65.8 87.9L64.5 88.5z","f":"#E8302A","m":"sway","q":[63,95],"p":0},{"d":"M67 68.2L68.1 68.7L65.6 89L64.5 88.5z","f":"#000000","o":0.19,"m":"sway","q":[63,95],"p":0},{"d":"M68.1 68.7L69.3 69.1L66.8 89.3L65.6 89z","f":"#000000","o":0.15,"m":"sway","q":[63,95],"p":0},{"d":"M69.3 69.1L70.4 69.6L68 89.8L66.8 89.3z","f":"#000000","o":0.09,"m":"sway","q":[63,95],"p":0},{"d":"M71.6 69.9L72.8 70.2L70.3 90.4L69.1 90.2z","f":"#FFFFFF","o":0.04,"m":"sway","q":[63,95],"p":0},{"d":"M72.8 70.2L74 70.3L71.5 90.6L70.3 90.4z","f":"#FFFFFF","o":0.09,"m":"sway","q":[63,95],"p":0},{"d":"M74 70.3L75.2 70.3L72.7 90.5L71.5 90.6z","f":"#FFFFFF","o":0.13,"m":"sway","q":[63,95],"p":0},{"d":"M75.2 70.3L76.4 70L73.9 90.3L72.7 90.5z","f":"#FFFFFF","o":0.17,"m":"sway","q":[63,95],"p":0},{"d":"M76.4 70L77.7 69.6L75.2 89.9L73.9 90.3z","f":"#FFFFFF","o":0.19,"m":"sway","q":[63,95],"p":0},{"d":"M77.7 69.6L78.9 69.1L76.5 89.4L75.2 89.9z","f":"#FFFFFF","o":0.2,"m":"sway","q":[63,95],"p":0},{"d":"M78.9 69.1L80.2 68.7L77.7 89L76.5 89.4z","f":"#FFFFFF","o":0.19,"m":"sway","q":[63,95],"p":0},{"d":"M80.2 68.7L81.5 68.4L79 88.7L77.7 89z","f":"#FFFFFF","o":0.17,"m":"sway","q":[63,95],"p":0},{"d":"M81.5 68.4L82.7 68.2L80.2 88.4L79 88.7z","f":"#FFFFFF","o":0.13,"m":"sway","q":[63,95],"p":0},{"d":"M82.7 68.2L83.9 68L81.4 88.2L80.2 88.4z","f":"#FFFFFF","o":0.09,"m":"sway","q":[63,95],"p":0},{"d":"M83.9 68L85.1 68L82.6 88.3L81.4 88.2z","f":"#FFFFFF","o":0.04,"m":"sway","q":[63,95],"p":0},{"d":"M86.3 68.3L87.5 68.6L85 88.8L83.8 88.5z","f":"#000000","o":0.09,"m":"sway","q":[63,95],"p":0},{"d":"M87.5 68.6L88.6 69.1L86.1 89.4L85 88.8z","f":"#000000","o":0.15,"m":"sway","q":[63,95],"p":0},{"d":"M88.6 69.1L89.8 69.7L87.3 90L86.1 89.4z","f":"#000000","o":0.19,"m":"sway","q":[63,95],"p":0},{"d":"M89.8 69.7L90.9 70.4L88.4 90.7L87.3 90z","f":"#000000","o":0.22,"m":"sway","q":[63,95],"p":0},{"d":"M90.9 70.4L92 71.2L89.5 91.4L88.4 90.7z","f":"#000000","o":0.24,"m":"sway","q":[63,95],"p":0},{"d":"M92 71.2L93.1 71.9L90.6 92.2L89.5 91.4z","f":"#000000","o":0.24,"m":"sway","q":[63,95],"p":0},{"d":"M93.1 71.9L94.2 72.6L91.8 92.8L90.6 92.2z","f":"#000000","o":0.21,"m":"sway","q":[63,95],"p":0},{"d":"M94.2 72.6L95.4 73.2L92.9 93.4L91.8 92.8z","f":"#000000","o":0.18,"m":"sway","q":[63,95],"p":0},{"d":"M95.4 73.2L96.5 73.6L94 93.9L92.9 93.4z","f":"#000000","o":0.12,"m":"sway","q":[63,95],"p":0},{"d":"M96.5 73.6L97.7 73.9L95.2 94.2L94 93.9z","f":"#000000","o":0.06,"m":"sway","q":[63,95],"p":0},{"d":"M66.5 65.8L62.9 94.9","s":"#7C8792","w":2.4,"m":"sway","q":[63,95],"p":0},{"d":"M66.5 65.8L62.9 94.9","s":"#F3F6F8","w":1.52,"m":"sway","q":[63,95],"p":0},{"d":"M66.8 65.9L63.2 94.9","s":"#B9C2CB","w":0.48,"m":"sway","q":[63,95],"p":0},{"d":"M64.9 64.8C65 63.9 65.8 63.3 66.8 63.4C67.7 63.5 68.3 64.3 68.2 65.2C68.1 66.2 67.3 66.8 66.4 66.7C65.4 66.6 64.8 65.8 64.9 64.8z","f":["#FFE58A","#D99A1C"],"s":"#8F5A12","w":0.48,"m":"sway","q":[63,95],"p":0}]' where id = 'palestine';
