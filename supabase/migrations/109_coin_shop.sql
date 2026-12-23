-- 109: the coin shop: picture frames, name fonts and colours, profile themes and effects, special chat themes,
-- and a welcome gift of 100 coins.
-- Safe to run more than once (prices the owner changed stay as they are).
--
-- Coins are still points: what you spend here is gone, and nothing here gives reach, badges or a tick.
-- Everything goes through the functions below; the app can only read.

create table if not exists public.shop_items (
  id         text primary key check (id ~ '^[a-z]{2,20}$'),
  kind       text not null check (kind in ('frame', 'font', 'name', 'profile', 'effect', 'theme')),   -- 'theme' is for chats
  name       text not null,
  price      bigint not null check (price between 1 and 1000000),
  style      text not null default '',              -- how the app draws it: 'ring', 'ring-spin', 'gradient', 'rain', a font's name...
  colors     text[] not null default '{}',          -- names: first half for light screens, second half for dark ones
  on_sale    boolean not null default true,
  sort       int not null default 0
);
create table if not exists public.shop_owned (
  profile_id uuid not null references public.profiles (id) on delete cascade,
  item_id    text not null references public.shop_items (id),
  gift_from  uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now(),
  primary key (profile_id, item_id)
);
-- What a profile wears now. Whoever can see the profile can see this.
create table if not exists public.profile_looks (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  wears      jsonb not null default '{}'            -- kind -> shop item, such as {"frame": "aurora", "font": "script"}
);
-- One welcome gift for each account, whichever of its profiles took it. Private: it would show who shares an account.
create table if not exists public.coin_welcome (
  owner_id   uuid primary key references auth.users (id) on delete cascade,
  created_at timestamptz not null default now()
);

alter table public.shop_items enable row level security;
alter table public.shop_owned enable row level security;
alter table public.profile_looks enable row level security;
alter table public.coin_welcome enable row level security;      -- and no policies: only the functions below use it
drop policy if exists "shop items readable" on public.shop_items;
create policy "shop items readable" on public.shop_items for select to authenticated using (true);
drop policy if exists "own shop things" on public.shop_owned;
create policy "own shop things" on public.shop_owned for select to authenticated using (public.owns(profile_id));
drop policy if exists "looks of profiles you can see" on public.profile_looks;
create policy "looks of profiles you can see" on public.profile_looks for select to authenticated
  using (exists (select 1 from public.profiles p where p.id = profile_id));
revoke all on public.shop_items, public.shop_owned, public.profile_looks, public.coin_welcome from public, anon, authenticated;
grant select on public.shop_items, public.shop_owned, public.profile_looks to authenticated;

insert into public.shop_items (id, kind, name, price, style, colors, sort) values
  ('sunrise', 'frame', 'Sunrise', 60, 'ring', '{#FFB03A,#FF4F7B}', 1),
  ('river', 'frame', 'River', 60, 'ring', '{#1FC8DB,#2F6FED}', 2),
  ('leaf', 'frame', 'Leaf', 60, 'ring', '{#A8E063,#1E9E5A}', 3),
  ('shiuli', 'frame', 'Shiuli', 100, 'petals', '{#FFF6E9,#FF8A3D}', 4),
  ('krishnachura', 'frame', 'Krishnachura', 100, 'petals', '{#FF3B30,#FFB347}', 5),
  ('nakshi', 'frame', 'Nakshi', 120, 'stitch', '{#D62839,#FFFFFF,#0B7A4B}', 6),
  ('aurora', 'frame', 'Aurora', 200, 'ring-spin', '{#3DF5B0,#4C7DFF,#C04CFF,#FF5FA2}', 7),
  ('firefly', 'frame', 'Fireflies', 200, 'beads-spin', '{#FFE45C,#3FA34D}', 8),
  ('bloom', 'frame', 'Bloom', 220, 'petals-spin', '{#FF8CC6,#FFD1E8}', 9),
  ('ember', 'frame', 'Ember', 220, 'glow', '{#FFC24B,#FF4D2E}', 10),
  ('starlight', 'frame', 'Starlight', 250, 'stars', '{#FFE27A,#8FB8FF}', 11),
  ('neon', 'frame', 'Neon', 250, 'glow', '{#38F0FF,#C04CFF}', 12),
  ('script', 'font', 'Script', 100, 'pacifico', '{}', 1),
  ('handwritten', 'font', 'Handwritten', 80, 'caveat', '{}', 2),
  ('elegant', 'font', 'Elegant', 80, 'playfair', '{}', 3),
  ('future', 'font', 'Future', 100, 'orbitron', '{}', 4),
  ('bubbly', 'font', 'Bubbly', 80, 'fredoka', '{}', 5),
  ('legend', 'font', 'Legend', 100, 'pirata', '{}', 6),
  ('coral', 'name', 'Coral', 60, '', '{#D63A2F,#FF8A75}', 1),
  ('sky', 'name', 'Sky', 60, '', '{#1565D8,#6CB2FF}', 2),
  ('mint', 'name', 'Mint', 60, '', '{#0B7F55,#4FE0A8}', 3),
  ('sunsetglow', 'name', 'Sunset glow', 120, 'gradient', '{#D9480F,#C2266E,#FFB057,#FF7EB3}', 4),
  ('lagoon', 'name', 'Lagoon', 120, 'gradient', '{#0B7285,#3B5BDB,#4DEBD0,#7FA8FF}', 5),
  ('orchid', 'name', 'Orchid', 120, 'gradient', '{#7A3FE0,#C2266E,#B79BFF,#FF8CBF}', 6),
  ('goldrush', 'name', 'Gold rush', 180, 'shine', '{#8A5A00,#D08A00,#FFC44D,#FFF0B8}', 7),
  ('nebula', 'name', 'Nebula', 180, 'shine', '{#5F3DC4,#1565D8,#C9A6FF,#7FE3FF}', 8),
  ('lava', 'name', 'Lava', 180, 'shine', '{#C92A2A,#D9480F,#FF7A59,#FFD27A}', 9),
  ('dusk', 'profile', 'Dusk', 150, '', '{#7B4FE0,#F0607F}', 1),
  ('deepsea', 'profile', 'Deep sea', 150, '', '{#1479B8,#17B8A6}', 2),
  ('garden', 'profile', 'Garden', 150, '', '{#3E9B4F,#D4B72C}', 3),
  ('rosewater', 'profile', 'Rosewater', 150, '', '{#E85D9E,#FFB38A}', 4),
  ('saffron', 'profile', 'Saffron', 150, '', '{#E08A00,#C2321F}', 5),
  ('night', 'profile', 'Night sky', 150, '', '{#26408B,#7A3FE0}', 6),
  ('rain', 'effect', 'Rain', 200, 'rain', '{#BFE3FF}', 1),
  ('fireflies', 'effect', 'Glow bugs', 200, 'bugs', '{#FFE86B,#B7F56B}', 2),
  ('petalfall', 'effect', 'Falling petals', 200, 'petals', '{#FFB3D1,#FF8CBF,#FFE0EC}', 3),
  ('stardust', 'effect', 'Stardust', 200, 'stars', '{#FFFFFF,#FFE9A8}', 4),
  ('monsoon', 'theme', 'Monsoon', 50, '', '{#3E8E9E,#23456B}', 1),
  ('rickshaw', 'theme', 'Rickshaw', 50, '', '{#E0338A,#E8590C}', 2),
  ('teagarden', 'theme', 'Tea garden', 50, '', '{#6E9B2D,#2F6B3A}', 3),
  ('twilight', 'theme', 'Twilight', 50, '', '{#8E54E9,#C2417C}', 4),
  ('padma', 'theme', 'Padma', 50, '', '{#2C7BE5,#0FA3A3}', 5),
  ('lantern', 'theme', 'Lantern', 50, '', '{#D9730D,#8E2A2A}', 6)
on conflict (id) do nothing;

-- What was bought is a line in the history like any other movement.
alter table public.coin_ledger drop constraint if exists coin_ledger_kind_check;
alter table public.coin_ledger add constraint coin_ledger_kind_check check (kind in ('sent', 'received', 'given', 'taken', 'spent'));

-- The whole shop page: what you have, wear and can buy.
create or replace function public.my_shop()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'balance', coalesce((select balance from public.coin_balances where profile_id = public.me()), 0),
    'welcome', exists (select 1 from public.profile_owners o join public.profiles p on p.id = o.profile_id
                        where o.profile_id = public.me() and not p.is_bot
                          and not exists (select 1 from public.coin_welcome w where w.owner_id = o.owner_id)),
    'wears', coalesce((select wears from public.profile_looks where profile_id = public.me()), '{}'),
    'items', coalesce((select json_agg(x order by x.kind, x.sort, x.id) from (
      select i.id, i.kind, i.name, i.price, i.style, i.colors, i.on_sale, i.sort, o.item_id is not null as owned
        from public.shop_items i left join public.shop_owned o on o.item_id = i.id and o.profile_id = public.me()
       where i.on_sale or o.item_id is not null or public.staff_role() = 'owner') x), '[]'));
$$;

create or replace function public.claim_welcome_coins()
returns bigint language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_owner uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select o.owner_id into v_owner from public.profile_owners o join public.profiles p on p.id = o.profile_id
   where o.profile_id = v_me and o.owner_id = auth.uid() and not p.is_bot;
  if v_owner is null then raise exception 'not_allowed'; end if;
  insert into public.coin_welcome (owner_id) values (v_owner) on conflict do nothing;
  if not found then raise exception 'welcome_taken'; end if;
  perform porch_private.coin_move(v_me, 100, 'given', null, 'Welcome gift', null);
  return (select balance from public.coin_balances where profile_id = v_me);
end;
$$;

-- Buy something for yourself, or for a friend (p_to). p_price: what the app showed, so nobody pays a price they didn't see.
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
  insert into public.shop_owned (profile_id, item_id, gift_from) values (v_for, i.id, nullif(v_me, v_for)) on conflict do nothing;
  if not found then raise exception 'shop_has_it'; end if;
  perform porch_private.coin_move(v_me, -i.price, 'spent', nullif(v_for, v_me), i.name, p_request);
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

-- Put on something you have, or take it off (p_item null).
create or replace function public.wear_shop_item(p_kind text, p_item text)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() or p_kind is null or p_kind not in ('frame', 'font', 'name', 'profile', 'effect') then raise exception 'not_allowed'; end if;
  if p_item is not null and not exists (select 1 from public.shop_owned o join public.shop_items i on i.id = o.item_id
       where o.profile_id = v_me and o.item_id = p_item and i.kind = p_kind) then raise exception 'shop_not_yours'; end if;
  insert into public.profile_looks as l (profile_id, wears)
  values (v_me, case when p_item is null then '{}' else jsonb_build_object(p_kind, p_item) end)
  on conflict (profile_id) do update set
    wears = case when p_item is null then l.wears - p_kind else l.wears || jsonb_build_object(p_kind, p_item) end;
end;
$$;

-- The owner changes a price, or hides something from the shop (people keep what they have).
create or replace function public.owner_shop_item(p_item text, p_price bigint, p_on_sale boolean)
returns void language plpgsql security definer set search_path = public as $$
declare i public.shop_items;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_price is null or p_price < 1 or p_price > 1000000 or p_on_sale is null then raise exception 'bad_amount'; end if;
  select * into i from public.shop_items where id = p_item for update;
  if i.id is null then raise exception 'shop_gone'; end if;
  if i.price = p_price and i.on_sale = p_on_sale then return; end if;
  update public.shop_items set price = p_price, on_sale = p_on_sale where id = p_item;
  perform public.audit('shop.changed', null, jsonb_build_object('item', i.name, 'amount', p_price, 'was', i.price, 'on_sale', p_on_sale));
end;
$$;

-- Chat themes from the shop: whoever owns one can put it on a chat, and everyone in the chat sees it.
alter table public.chats drop constraint if exists chats_theme_check;
alter table public.chats add constraint chats_theme_check check (theme ~ '^[a-z]{2,20}$');
create or replace function public.set_chat_theme(p_chat uuid, p_theme text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_theme text := nullif(nullif(lower(trim(coalesce(p_theme, ''))), ''), 'default');
  v_name text := 'Classic';
begin
  if public.is_banned() or not public.in_chat(p_chat) then raise exception 'not_allowed'; end if;
  if v_theme in ('sunset', 'ocean', 'forest', 'berry', 'lavender', 'candy', 'midnight', 'mono', 'gold', 'love') then
    v_name := initcap(v_theme);
  elsif v_theme is not null then
    select i.name into v_name from public.shop_items i join public.shop_owned o on o.item_id = i.id and o.profile_id = v_me
     where i.id = v_theme and i.kind = 'theme';
    if v_name is null then raise exception 'shop_not_yours'; end if;
  end if;
  update public.chats set theme = v_theme where id = p_chat and theme is distinct from v_theme;
  if not found then return; end if;
  perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' changed the theme to ' || v_name);
end;
$$;

revoke all on function public.my_shop(), public.claim_welcome_coins(), public.buy_shop_item(text, bigint, uuid, uuid), public.wear_shop_item(text, text),
  public.owner_shop_item(text, bigint, boolean), public.set_chat_theme(uuid, text) from public, anon;
grant execute on function public.my_shop(), public.claim_welcome_coins(), public.buy_shop_item(text, bigint, uuid, uuid), public.wear_shop_item(text, text),
  public.owner_shop_item(text, bigint, boolean), public.set_chat_theme(uuid, text) to authenticated;
