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
update public.shop_items set art = '[{"d":"M64.03 10.91C64.28 9.99 64.55 8.98 65.12 8.27C65.69 7.56 66.59 6.98 67.46 6.66C68.32 6.33 69.35 6.33 70.30 6.33C71.25 6.34 72.21 6.61 73.16 6.68C74.12 6.75 75.08 6.77 76.04 6.75C77.00 6.73 77.96 6.64 78.92 6.56C79.88 6.47 80.83 6.33 81.78 6.23C82.74 6.12 83.69 6.00 84.65 5.93C85.61 5.86 86.57 5.80 87.53 5.81C88.49 5.83 89.46 5.87 90.41 6.01C91.35 6.14 92.36 6.23 93.22 6.60C94.08 6.97 94.92 7.55 95.58 8.21C96.23 8.88 96.79 9.73 97.17 10.59C97.55 11.46 97.79 12.43 97.87 13.38C97.95 14.32 97.76 15.29 97.65 16.24C97.55 17.20 97.39 18.15 97.25 19.10C97.12 20.05 96.99 21.00 96.85 21.95C96.72 22.91 96.69 23.89 96.45 24.81C96.21 25.73 95.96 26.75 95.40 27.46C94.83 28.17 93.93 28.77 93.06 29.07C92.20 29.38 91.16 29.34 90.21 29.30C89.26 29.25 88.32 28.92 87.37 28.80C86.42 28.68 85.46 28.61 84.50 28.59C83.54 28.57 82.58 28.62 81.62 28.69C80.66 28.76 79.71 28.88 78.75 28.98C77.79 29.09 76.84 29.22 75.89 29.31C74.93 29.40 73.97 29.50 73.01 29.52C72.05 29.55 71.08 29.55 70.13 29.47C69.18 29.38 68.16 29.35 67.29 29.02C66.41 28.69 65.55 28.14 64.88 27.50C64.21 26.85 63.65 25.99 63.27 25.13C62.88 24.27 62.66 23.28 62.59 22.34C62.51 21.40 62.72 20.43 62.83 19.47C62.93 18.52 63.09 17.57 63.23 16.62C63.36 15.67 63.49 14.72 63.63 13.76C63.76 12.81 63.78 11.82 64.03 10.91z","s":"#000000","w":3.3,"o":0.15,"m":"bob","p":0},{"d":"M64.03 10.91C64.28 9.99 64.55 8.98 65.12 8.27C65.69 7.56 66.59 6.98 67.46 6.66C68.32 6.33 69.35 6.33 70.30 6.33C71.25 6.34 72.21 6.61 73.16 6.68C74.12 6.75 75.08 6.77 76.04 6.75C77.00 6.73 77.96 6.64 78.92 6.56C79.88 6.47 80.83 6.33 81.78 6.23C82.74 6.12 83.69 6.00 84.65 5.93C85.61 5.86 86.57 5.80 87.53 5.81C88.49 5.83 89.46 5.87 90.41 6.01C91.35 6.14 92.36 6.23 93.22 6.60C94.08 6.97 94.92 7.55 95.58 8.21C96.23 8.88 96.79 9.73 97.17 10.59C97.55 11.46 97.79 12.43 97.87 13.38C97.95 14.32 97.76 15.29 97.65 16.24C97.55 17.20 97.39 18.15 97.25 19.10C97.12 20.05 96.99 21.00 96.85 21.95C96.72 22.91 96.69 23.89 96.45 24.81C96.21 25.73 95.96 26.75 95.40 27.46C94.83 28.17 93.93 28.77 93.06 29.07C92.20 29.38 91.16 29.34 90.21 29.30C89.26 29.25 88.32 28.92 87.37 28.80C86.42 28.68 85.46 28.61 84.50 28.59C83.54 28.57 82.58 28.62 81.62 28.69C80.66 28.76 79.71 28.88 78.75 28.98C77.79 29.09 76.84 29.22 75.89 29.31C74.93 29.40 73.97 29.50 73.01 29.52C72.05 29.55 71.08 29.55 70.13 29.47C69.18 29.38 68.16 29.35 67.29 29.02C66.41 28.69 65.55 28.14 64.88 27.50C64.21 26.85 63.65 25.99 63.27 25.13C62.88 24.27 62.66 23.28 62.59 22.34C62.51 21.40 62.72 20.43 62.83 19.47C62.93 18.52 63.09 17.57 63.23 16.62C63.36 15.67 63.49 14.72 63.63 13.76C63.76 12.81 63.78 11.82 64.03 10.91z","f":["#F6F8FA","#E8EBEF","#E0E4E9","#E1E5EA","#EAEEF1","#F7F9FB","#FCFCFD","#FEFEFE","#FDFDFE","#F9FAFC","#F0F3F5","#E4E7EC","#DFE3E8","#E4E7EC","#F0F3F5","#F9FAFC","#FDFDFE","#FEFEFE","#FCFCFD","#F7F9FB","#EAEEF1","#E1E5EA","#E0E4E9","#E8EBEF","#F6F8FA","#FBFCFD","#FEFEFE","#FDFEFE","#FAFBFC","#F3F5F8","#E6E9EE","#DFE3E9","#E2E6EB","#EDF0F3","#F8FAFB","#FCFDFE","#FEFEFE","#FCFDFE","#F8FAFB","#EDF0F3","#E2E6EB"],"m":"bob","p":0},{"d":"M64.03 10.91L64.25 9.94L64.61 9.06L65.11 8.28L65.73 7.62L66.47 7.09L67.30 6.70L68.21 6.44L69.17 6.32L70.16 6.31L71.16 6.43L71.16 6.43L72.66 6.64L74.17 6.75L75.69 6.77L77.23 6.70L78.77 6.57L80.32 6.40L81.88 6.22L83.43 6.04L84.97 5.90L86.51 5.82L88.04 5.81L89.55 5.90L91.05 6.09L92.54 6.37L92.54 6.37L93.51 6.70L94.43 7.21L95.28 7.89L96.03 8.71L96.68 9.64L97.20 10.65L97.58 11.71L97.82 12.78L97.91 13.85L97.85 14.88L97.67 16.09L96.05 15.43L94.42 14.82L92.77 14.30L91.11 13.89L89.43 13.60L87.74 13.44L86.02 13.40L84.29 13.46L82.56 13.61L80.81 13.81L79.06 14.02L77.32 14.20L75.58 14.33L73.86 14.36L72.15 14.29L70.46 14.09L68.79 13.76L67.13 13.31L65.49 12.75L63.86 12.12z","f":["#1F1F23","#18181B","#131316","#141416","#19191C","#222227","#313138","#393940","#36363D","#29292E","#1C1C1F","#151518","#131315","#151518","#1C1C1F","#29292E","#36363D","#393940","#313138","#222227","#19191C","#141416","#131316","#18181B","#1F1F23","#2F2F35","#383840","#37373E","#2C2C32","#1D1D21","#171719","#131316","#151517","#1A1A1E","#26262B","#34343B","#393941","#34343B","#26262B","#1A1A1E","#151517"],"m":"bob","p":0},{"d":"M96.44 24.90L96.22 25.87L95.86 26.75L95.36 27.52L94.74 28.17L94.00 28.68L93.17 29.05L92.27 29.27L91.32 29.36L90.33 29.32L89.34 29.15L89.34 29.15L87.85 28.86L86.35 28.68L84.84 28.59L83.31 28.59L81.77 28.68L80.23 28.82L78.67 28.99L77.12 29.18L75.57 29.35L74.03 29.48L72.49 29.54L70.97 29.53L69.46 29.42L67.96 29.21L67.96 29.21L66.98 28.93L66.05 28.47L65.20 27.83L64.44 27.04L63.79 26.13L63.27 25.14L62.89 24.09L62.64 23.02L62.56 21.96L62.62 20.93L62.79 19.72L64.42 20.34L66.06 20.90L67.72 21.35L69.39 21.68L71.08 21.88L72.79 21.95L74.51 21.92L76.25 21.79L77.99 21.61L79.74 21.40L81.49 21.20L83.23 21.06L84.96 20.99L86.67 21.03L88.37 21.19L90.04 21.48L91.70 21.89L93.35 22.41L94.98 23.02L96.61 23.69z","f":["#0E9F57","#0A8D4C","#088246","#088447","#0B904E","#12A35B","#23B36C","#2BBC74","#28B871","#19AA62","#0C9752","#098849","#088145","#098849","#0C9752","#19AA62","#28B871","#2BBC74","#23B36C","#12A35B","#0B904E","#088447","#088246","#0A8D4C","#0E9F57","#20B169","#2BBB74","#29BA72","#1DAD66","#0D9B55","#098A4B","#088246","#088548","#0C9450","#16A65F","#26B66F","#2CBC75","#26B66F","#16A65F","#0C9450","#088548"],"m":"bob","p":0},{"d":"M63.79 26.13L63.27 25.14L62.89 24.09L62.64 23.02L62.56 21.96L62.62 20.93L64.03 10.91L64.25 9.94L64.61 9.06L65.11 8.28L65.73 7.62L66.47 7.09L74.97 17.03L75.17 17.22L75.31 17.48L75.38 17.78L75.37 18.10L75.29 18.44L75.13 18.75L74.92 19.02L74.66 19.24z","f":["#E8342F","#D92A27","#D02523","#D12523","#DC2C29","#EA3933","#F34D45","#F8584E","#F6534A","#EE423B","#E2302C","#D42725","#CF2422","#D42725","#E2302C","#EE423B","#F6534A","#F8584E","#F34D45","#EA3933","#DC2C29","#D12523","#D02523","#D92A27","#E8342F","#F24A42","#F8574D","#F7554C","#F0463F","#E5322D","#D62926","#CF2422","#D32624","#DF2E2A","#EC3D37","#F55148","#F8584E","#F55148","#EC3D37","#DF2E2A","#D32624"],"m":"bob","p":0},{"d":"M64.03 10.91C64.28 9.99 64.55 8.98 65.12 8.27C65.69 7.56 66.59 6.98 67.46 6.66C68.32 6.33 69.35 6.33 70.30 6.33C71.25 6.34 72.21 6.61 73.16 6.68C74.12 6.75 75.08 6.77 76.04 6.75C77.00 6.73 77.96 6.64 78.92 6.56C79.88 6.47 80.83 6.33 81.78 6.23C82.74 6.12 83.69 6.00 84.65 5.93C85.61 5.86 86.57 5.80 87.53 5.81C88.49 5.83 89.46 5.87 90.41 6.01C91.35 6.14 92.36 6.23 93.22 6.60C94.08 6.97 94.92 7.55 95.58 8.21C96.23 8.88 96.79 9.73 97.17 10.59C97.55 11.46 97.79 12.43 97.87 13.38C97.95 14.32 97.76 15.29 97.65 16.24C97.55 17.20 97.39 18.15 97.25 19.10C97.12 20.05 96.99 21.00 96.85 21.95C96.72 22.91 96.69 23.89 96.45 24.81C96.21 25.73 95.96 26.75 95.40 27.46C94.83 28.17 93.93 28.77 93.06 29.07C92.20 29.38 91.16 29.34 90.21 29.30C89.26 29.25 88.32 28.92 87.37 28.80C86.42 28.68 85.46 28.61 84.50 28.59C83.54 28.57 82.58 28.62 81.62 28.69C80.66 28.76 79.71 28.88 78.75 28.98C77.79 29.09 76.84 29.22 75.89 29.31C74.93 29.40 73.97 29.50 73.01 29.52C72.05 29.55 71.08 29.55 70.13 29.47C69.18 29.38 68.16 29.35 67.29 29.02C66.41 28.69 65.55 28.14 64.88 27.50C64.21 26.85 63.65 25.99 63.27 25.13C62.88 24.27 62.66 23.28 62.59 22.34C62.51 21.40 62.72 20.43 62.83 19.47C62.93 18.52 63.09 17.57 63.23 16.62C63.36 15.67 63.49 14.72 63.63 13.76C63.76 12.81 63.78 11.82 64.03 10.91z","s":"#FFFFFF","w":1.5,"m":"bob","p":0}]' where id = 'palestine';
