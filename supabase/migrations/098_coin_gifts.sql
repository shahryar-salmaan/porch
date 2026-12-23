-- 098: give Porch coins to the person who wrote a post. Safe to run more than once.
--
-- Everyone who can see the post sees how many coins it got; only its author sees who gave them.
-- The coins move like any other (097): one line for each person in coin_ledger, with the post's number.

alter table public.coin_ledger add column if not exists post_id bigint references public.posts (id) on delete set null;
create index if not exists coin_ledger_post_idx on public.coin_ledger (post_id) where post_id is not null;

-- What each person gave to a post, and the post's total (kept ready, so the feed only looks up one row).
create table if not exists public.post_gifts (
  post_id    bigint not null references public.posts (id) on delete cascade,
  profile_id uuid not null references public.profiles (id) on delete cascade,
  amount     bigint not null check (amount > 0),
  times      int not null default 1,
  updated_at timestamptz not null default now(),
  primary key (post_id, profile_id)
);
create index if not exists post_gifts_profile_idx on public.post_gifts (profile_id);
create table if not exists public.post_gift_totals (
  post_id bigint primary key references public.posts (id) on delete cascade,
  coins   bigint not null default 0
);
alter table public.post_gifts enable row level security;         -- and no policies: read only through the functions below
alter table public.post_gift_totals enable row level security;
revoke all on public.post_gifts, public.post_gift_totals from public, anon, authenticated;

create or replace function public.gift_post(p_post bigint, p_amount bigint, p_request uuid)
returns json language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); r public.posts; v_times int; v_text text;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_request is null or p_amount is null or p_amount < 1 or p_amount > 1000 then raise exception 'bad_amount'; end if;
  select * into r from public.posts where id = p_post;
  if r.id is null or not public.can_see_post_as(v_me, p_post) then raise exception 'not_allowed'; end if;
  if public.owns(r.author_id) then raise exception 'coins_own_post'; end if;
  if exists (select 1 from public.profiles where id = r.author_id and is_bot) then raise exception 'not_allowed'; end if;
  -- both people's rows, always locked in the same order (as in send_coins)
  insert into public.coin_balances (profile_id) select x from unnest(array[v_me, r.author_id]) x order by x on conflict do nothing;
  perform 1 from public.coin_balances where profile_id in (v_me, r.author_id) order by profile_id for update;
  if not exists (select 1 from public.coin_ledger where profile_id = v_me and request_id = p_request) then
    if (select count(*) from public.coin_ledger where profile_id = v_me and kind = 'sent' and created_at > now() - interval '1 day') >= 50
       or coalesce((select times from public.post_gifts where post_id = p_post and profile_id = v_me), 0) >= 10 then
      raise exception 'rate_limited' using hint = 'coins';
    end if;
    update public.coin_balances set balance = balance - p_amount, updated_at = now() where profile_id = v_me and balance >= p_amount;
    if not found then raise exception 'not_enough_coins'; end if;
    update public.coin_balances set balance = balance + p_amount, updated_at = now() where profile_id = r.author_id;
    insert into public.coin_ledger (profile_id, amount, kind, other, post_id, request_id) values
      (v_me, -p_amount, 'sent', r.author_id, p_post, p_request),
      (r.author_id, p_amount, 'received', v_me, p_post, null);
    insert into public.post_gifts as g (post_id, profile_id, amount) values (p_post, v_me, p_amount)
      on conflict (post_id, profile_id) do update set amount = g.amount + excluded.amount, times = g.times + 1, updated_at = now();
    insert into public.post_gift_totals as t (post_id, coins) values (p_post, p_amount)
      on conflict (post_id) do update set coins = t.coins + excluded.coins;
    v_text := trim(r.body);
    perform public.give_notice(r.author_id, 'message', 'Your post got ' || p_amount || case when p_amount = 1 then ' coin' else ' coins' end,
      (select display_name from public.profiles where id = v_me) || ' gave coins to your post.'
        || case when v_text <> '' then E'\n\n"' || left(v_text, 120) || case when char_length(v_text) > 120 then '…' else '' end || '"' else '' end);
  end if;
  return public.post_gift_info(p_post);
end;
$$;

-- For the gift window: the post's coins, what you gave, what you have; and for its author, who gave.
create or replace function public.post_gift_info(p_post bigint)
returns json language plpgsql stable security definer set search_path = public as $$
declare v_me uuid := public.me(); v_author uuid;
begin
  if v_me is null or not public.can_see_post_as(v_me, p_post) then raise exception 'not_allowed'; end if;
  select author_id into v_author from public.posts where id = p_post;
  return json_build_object(
    'coins', coalesce((select coins from public.post_gift_totals where post_id = p_post), 0),
    'mine', coalesce((select amount from public.post_gifts where post_id = p_post and profile_id = v_me), 0),
    'balance', coalesce((select balance from public.coin_balances where profile_id = v_me), 0),
    'givers', case when v_author = v_me then coalesce((select json_agg(x) from (
      select p.id, p.username, p.display_name, p.avatar_url, p.verified, g.amount
        from public.post_gifts g join public.profiles p on p.id = g.profile_id
       where g.post_id = p_post and not public.blocked_either(v_me, p.id)
       order by g.amount desc, g.updated_at desc limit 100) x), '[]') else '[]' end);
end;
$$;

-- As in 097, with the post a movement was for.
create or replace function public.my_coins()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'balance', coalesce((select balance from public.coin_balances where profile_id = public.me()), 0),
    'history', coalesce((select json_agg(h order by h.id desc) from (
      select l.id, l.amount, l.kind, l.note, l.created_at, l.post_id, p.username as other_username, p.display_name as other_name, p.avatar_url as other_avatar
        from public.coin_ledger l left join public.profiles p on p.id = l.other
       where l.profile_id = public.me() order by l.id desc limit 100) h), '[]'));
$$;

-- As in 079, with each post's coins (a quick key lookup).
create or replace function public.feed_posts_with_photos(p_tab text default 'for_you', p_before timestamptz default null, p_limit int default 20, p_author uuid default null, p_community uuid default null, p_post bigint default null, p_offset int default 0)
returns jsonb
language sql
stable
security definer
set search_path to 'public'
as $function$
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality')
    || jsonb_build_object('additional_image_urls', p.additional_image_urls, 'bookmark_id', b.id,
                          'poll', public.poll_view(f.id),   -- null when the post has no poll (a quick key lookup)
                          'gift_coins', coalesce(g.coins, 0))
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  join public.posts p on p.id = f.id
  left join public.post_gift_totals g on g.post_id = f.id
  left join public.post_bookmarks b on b.post_id = f.id and b.profile_id = (select public.me());
$function$;

revoke all on function public.gift_post(bigint, bigint, uuid), public.post_gift_info(bigint), public.my_coins(),
  public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.gift_post(bigint, bigint, uuid), public.post_gift_info(bigint), public.my_coins(),
  public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;
