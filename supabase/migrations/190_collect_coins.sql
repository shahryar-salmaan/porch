-- 190: collecting coins. Something every day with one tap, a few quests each week, and some you can do once.
-- Safe to run more than once.
--
-- A quest is a row in `quests`; the owner changes them in Staff tools. What counts for a quest (`goal`) is worked out
-- by the database when somebody looks or collects, from what is there already: nothing new is watched or written down.
-- A reward is for an account, not a profile, so a second profile can't collect it again; other profiles of your own
-- and bots never count as "different people". A gift to everybody (`goal` = 'gift') is a quest too: nothing to do, a last
-- moment to claim it, and only for accounts that were there when it was made, or new ones would be made for it.
-- The coins move like any other: one line in coin_ledger.

create table if not exists public.quests (
  id          bigint generated always as identity primary key,
  goal        text not null check (goal in ('daily', 'play', 'talk', 'comment', 'reacted', 'post', 'follow', 'picture', 'gift')),
  every       text not null check (every in ('day', 'week', 'once')),
  target      int not null default 1 check (target between 1 and 50),
  coins       int not null check (coins between 1 and case when goal = 'gift' then 100000 else 1000 end),
  title       text not null default '' check (char_length(title) <= 80),   -- empty: Porch's own words for the goal
  live        boolean not null default true,
  ends_at     timestamptz,
  sort        int not null default 100,
  created_at  timestamptz not null default now(),
  check ((goal = 'daily') = (every = 'day')),
  check (goal <> 'gift' or (every = 'once' and ends_at is not null))
);
create unique index if not exists quests_one_daily on public.quests (goal) where goal = 'daily';

-- Who collected what. `period`: the day, the Monday of the week, or 1970 for a quest you can do once.
create table if not exists public.quest_done (
  owner_id    uuid not null references auth.users (id) on delete cascade,
  quest_id    bigint not null references public.quests (id) on delete cascade,
  period      date not null,
  coins       int not null,
  created_at  timestamptz not null default now(),
  primary key (owner_id, quest_id, period)
);
create index if not exists quest_done_quest_idx on public.quest_done (quest_id, period);

-- Read and written only through the functions below.
alter table public.quests enable row level security;
alter table public.quest_done enable row level security;
revoke all on public.quests, public.quest_done from anon, authenticated;

do $do$
begin
  if not exists (select 1 from public.quests) then
    insert into public.quests (goal, every, target, coins, sort) values
      ('daily', 'day', 1, 5, 1),
      ('talk', 'week', 3, 20, 10), ('play', 'week', 3, 20, 11), ('comment', 'week', 5, 20, 12),
      ('picture', 'once', 1, 20, 20), ('follow', 'once', 5, 20, 21), ('post', 'once', 1, 30, 22);
  end if;
end $do$;

-- The switch, in Staff tools -> Rules.
do $do$
declare d text := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
begin
  if position('coins.quests' in d) = 0 then
    if position('    (''bots.on''' in d) = 0 then raise exception 'migration 190: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', $r$    ('coins.quests',              'Coins',    'Collecting coins',              'Daily coins and quests. 1 is on, 0 is off.', 1, 0, 1),
    ('bots.on'$r$);
  end if;
end $do$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

-- Porch's own words for a quest, so they always say the right number.
create or replace function porch_private.quest_title(q public.quests)
returns text language sql immutable set search_path = public, pg_temp as $$
  select case when trim(q.title) <> '' then trim(q.title) else case q.goal
    when 'daily' then 'Today''s coins'
    when 'play' then case when q.target = 1 then 'Finish a game with someone' else 'Finish a game with ' || q.target || ' different people' end
    when 'talk' then case when q.target = 1 then 'Talk with a friend' else 'Talk with ' || q.target || ' friends' end
    when 'comment' then case when q.target = 1 then 'Comment on someone''s post' else 'Comment on posts by ' || q.target || ' people' end
    when 'reacted' then case when q.target = 1 then 'Get a reaction on a post' else 'Get reactions from ' || q.target || ' people' end
    when 'post' then case when q.every = 'once' and q.target = 1 then 'Write your first post' when q.target = 1 then 'Write a post' else 'Write ' || q.target || ' posts' end
    when 'follow' then case when q.target = 1 then 'Follow someone' else 'Follow ' || q.target || ' people' end
    when 'picture' then 'Add a profile picture' when 'gift' then 'A gift from Porch' end end;
$$;

-- Days and weeks are Dhaka's, as most people live there. A week starts on Monday.
create or replace function porch_private.quest_period(p_every text)
returns date language sql stable set search_path = public, pg_temp as $$
  select case p_every when 'day' then (now() at time zone 'Asia/Dhaka')::date
                      when 'week' then date_trunc('week', now() at time zone 'Asia/Dhaka')::date
                      else date '1970-01-01' end;
$$;

-- Who may collect: a person on a profile of their own; not a bot, not somebody suspended, not in the owner's view of somebody.
create or replace function porch_private.quest_owner()
returns uuid language sql stable security definer set search_path = public, pg_temp as $$
  select o.owner_id from public.profile_owners o join public.profiles p on p.id = o.profile_id
   where o.profile_id = public.me() and o.owner_id = auth.uid() and not p.is_bot and not public.is_banned()
     and coalesce(current_setting('porch.view_as', true), '') = '';
$$;

-- How far somebody is, never more than the target. Only numbers: for talking, only that both wrote, never what.
create or replace function porch_private.quest_count(q public.quests, p_me uuid, p_owner uuid)
returns int language plpgsql stable security definer set search_path = public, pg_temp as $$
declare since timestamptz; n int := 0;
begin
  if q.goal in ('daily', 'gift') then return 1; end if;
  if q.goal = 'picture' then return (select case when coalesce(avatar_url, '') <> '' then q.target else 0 end from public.profiles where id = p_me); end if;
  -- a quest you can do once counts from the day it was made; posts and follows from before count too
  since := case when q.every = 'week' then porch_private.quest_period('week')::timestamp at time zone 'Asia/Dhaka'
                when q.goal in ('post', 'follow') then '-infinity' else greatest(q.created_at, now() - interval '60 days') end;
  if q.goal = 'post' then
    select count(*) into n from (select 1 from public.posts where author_id = p_me and created_at >= since limit q.target) x;
  else
    select count(*) into n from (
      select distinct w.who from (
        select f.followee as who from public.follows f where q.goal = 'follow' and f.follower = p_me and f.created_at >= since
        union all
        select p.author_id from public.comments c join public.posts p on p.id = c.post_id
         where q.goal = 'comment' and c.author_id = p_me and c.created_at >= since
        union all
        select l.user_id from public.posts p join public.likes l on l.post_id = p.id
         where q.goal = 'reacted' and p.author_id = p_me and p.created_at >= since - interval '30 days' and l.created_at >= since
        union all
        select g.o_id from public.game_matches g where q.goal = 'play' and g.x_id = p_me and g.updated_at >= since and g.status in ('won', 'draw')
        union all
        select g.x_id from public.game_matches g where q.goal = 'play' and g.o_id = p_me and g.updated_at >= since and g.status in ('won', 'draw')
        union all
        select pl from public.ludo_games g, unnest(g.players) pl
         where q.goal = 'play' and g.players @> array[p_me] and g.updated_at >= since and g.status = 'won'
        union all
        select m.profile_id from (select distinct s.chat_id from public.messages s where q.goal = 'talk' and s.sender_id = p_me and s.created_at >= since) mine
          join public.chats c on c.id = mine.chat_id and c.kind = 'direct'
          join public.chat_members m on m.chat_id = c.id and m.profile_id <> p_me
         where public.are_friends(p_me, m.profile_id)
           and exists (select 1 from public.messages t where t.sender_id = m.profile_id and t.created_at >= since and t.chat_id = c.id)
      ) w
      join public.profiles p on p.id = w.who and not p.is_bot
      where w.who <> p_me and not exists (select 1 from public.profile_owners o where o.profile_id = w.who and o.owner_id = p_owner)
      limit q.target) x;
  end if;
  return least(coalesce(n, 0), q.target);
end $$;

-- There, switched on, and not over; a gift only for accounts older than it.
create or replace function porch_private.quest_open(q public.quests, p_owner uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select q.live and (q.ends_at is null or q.ends_at > now())
     and (q.goal <> 'gift' or exists (select 1 from auth.users u where u.id = p_owner and u.created_at <= q.created_at));
$$;

-- What you can collect now. A quest done once is left out after it was collected.
create or replace function public.my_quests()
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
declare v_me uuid := public.me(); v_owner uuid := porch_private.quest_owner();
begin
  if v_owner is null or public.rule('coins.quests') = 0 then return json_build_object('on', false, 'quests', '[]'::json); end if;
  return json_build_object('on', true,
    'week_ends', (porch_private.quest_period('week') + 7)::timestamp at time zone 'Asia/Dhaka',
    'quests', coalesce((select json_agg(json_build_object('id', x.id, 'goal', x.goal, 'every', x.every, 'title', x.words, 'target', x.target, 'coins', x.coins, 'ends_at', x.ends_at,
        'done', case when x.got then x.target else x.n end, 'collected', x.got) order by x.sort, x.id)
      from (select q.*, porch_private.quest_title(q) as words, d.quest_id is not null as got,
                   case when d.quest_id is null then porch_private.quest_count(q, v_me, v_owner) end as n
              from public.quests q left join public.quest_done d
                on d.quest_id = q.id and d.owner_id = v_owner and d.period = porch_private.quest_period(q.every)
             where porch_private.quest_open(q, v_owner) and not (q.every = 'once' and d.quest_id is not null)) x), '[]'::json));
end $$;

-- Collect one. Gives back what you have now. The row in quest_done is written first, so two taps can't count twice.
create or replace function public.claim_quest(p_quest bigint)
returns bigint language plpgsql security definer set search_path = public, pg_temp as $$
declare v_me uuid := public.me(); v_owner uuid := porch_private.quest_owner(); q public.quests;
begin
  if v_owner is null then raise exception 'not_allowed'; end if;
  select * into q from public.quests where id = p_quest;
  if q.id is null or not porch_private.quest_open(q, v_owner) or public.rule('coins.quests') = 0 then raise exception 'quest_over'; end if;
  insert into public.quest_done (owner_id, quest_id, period, coins) values (v_owner, q.id, porch_private.quest_period(q.every), q.coins) on conflict do nothing;
  if not found then raise exception 'quest_collected'; end if;
  if porch_private.quest_count(q, v_me, v_owner) < q.target then raise exception 'quest_not_yet'; end if;
  perform porch_private.coin_move(v_me, q.coins, 'given', null, porch_private.quest_title(q), null);
  return (select balance from public.coin_balances where profile_id = v_me);
end $$;

-- As before, and how many coins wait with nothing left to do: today's, or a gift (null: none), for the line on the Apps screen.
create or replace function public.my_coins()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'balance', coalesce((select balance from public.coin_balances where profile_id = public.me()), 0),
    'today', (select nullif(sum(q.coins), 0) from public.quests q
               where q.goal in ('daily', 'gift') and public.rule('coins.quests') > 0 and porch_private.quest_owner() is not null and porch_private.quest_open(q, auth.uid())
                 and not exists (select 1 from public.quest_done d where d.owner_id = auth.uid() and d.quest_id = q.id and d.period = porch_private.quest_period(q.every))),
    'history', coalesce((select json_agg(h order by h.id desc) from (
      select l.id, l.amount, l.kind, l.note, l.created_at, l.post_id, p.username as other_username, p.display_name as other_name, p.avatar_url as other_avatar
        from public.coin_ledger l left join public.profiles p on p.id = l.other
       where l.profile_id = public.me() order by l.id desc limit 100) h), '[]'));
$$;

-- The owner's list, with totals only: how often each was collected, never by whom.
create or replace function public.owner_quests()
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  return json_build_object('on', public.rule('coins.quests') > 0,
    'people', (select count(*) from public.profile_owners o join public.profiles p on p.id = o.profile_id where o.is_main and not p.is_bot),
    'coins_week', coalesce((select sum(coins) from public.quest_done where created_at >= porch_private.quest_period('week')::timestamp at time zone 'Asia/Dhaka'), 0),
    'people_week', (select count(distinct owner_id) from public.quest_done where created_at >= porch_private.quest_period('week')::timestamp at time zone 'Asia/Dhaka'),
    'quests', coalesce((select json_agg(json_build_object('id', q.id, 'goal', q.goal, 'every', q.every, 'target', q.target, 'coins', q.coins, 'title', q.title,
        'words', porch_private.quest_title(q), 'live', q.live, 'ends_at', q.ends_at, 'ended', coalesce(q.ends_at <= now(), false),
        'now', (select count(*) from public.quest_done d where d.quest_id = q.id and d.period = porch_private.quest_period(q.every)),
        'total', (select count(*) from public.quest_done d where d.quest_id = q.id)) order by q.sort, q.id) from public.quests q), '[]'::json));
end $$;

-- A new quest (p_id null) or a changed one. What a quest counts can't change afterwards: make a new one.
create or replace function public.owner_save_quest(p_id bigint, p_goal text, p_every text, p_target int, p_coins int, p_title text, p_live boolean, p_ends timestamptz)
returns bigint language plpgsql security definer set search_path = public, pg_temp as $$
declare q public.quests; v_target int := case when p_goal in ('daily', 'picture') then 1 else p_target end;
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if p_coins is null or p_coins not between 1 and 1000 then raise exception 'quest_coins'; end if;
  if v_target is null or v_target not between 1 and 50 then raise exception 'quest_target'; end if;
  if p_id is null then
    if (select count(*) from public.quests where live) >= 20 then raise exception 'quest_many'; end if;
    if p_goal = 'gift' then raise exception 'not_allowed'; end if;   -- owner_gift, which tells everybody
    if p_goal = 'picture' and p_every <> 'once' then raise exception 'quest_once'; end if;
    insert into public.quests (goal, every, target, coins, title, live, ends_at)
      values (p_goal, p_every, v_target, p_coins, trim(coalesce(p_title, '')), coalesce(p_live, true), p_ends) returning * into q;
  else
    update public.quests set target = case when goal in ('daily', 'picture') then 1 else v_target end, coins = p_coins, title = trim(coalesce(p_title, '')),
           live = coalesce(p_live, live), ends_at = p_ends where id = p_id and goal <> 'gift' returning * into q;
    if q.id is null then raise exception 'quest_over'; end if;
  end if;
  perform public.audit('quest.saved', null, jsonb_build_object('title', porch_private.quest_title(q), 'coins', q.coins, 'on', q.live, 'new', p_id is null));
  return q.id;
end $$;

-- A gift to everybody: a message from Porch in everyone's notifications, and coins to claim until it ends.
-- send_broadcast refuses a second message within ten minutes, so trying again can't make a second gift.
create or replace function public.owner_gift(p_title text, p_body text, p_coins int, p_hours int)
returns int language plpgsql security definer set search_path = public, pg_temp as $$
declare v_id bigint; v_n int;
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if p_coins is null or p_coins not between 1 and 100000 then raise exception 'gift_coins'; end if;
  if p_hours is null or p_hours not between 1 and 24 * 60 then raise exception 'gift_time'; end if;
  if public.rule('coins.quests') = 0 then raise exception 'gift_off'; end if;
  v_n := public.send_broadcast(p_title, p_body, 'https://porch.bd/#/coins');
  insert into public.quests (goal, every, target, coins, title, ends_at, sort)
    values ('gift', 'once', 1, p_coins, left(trim(p_title), 80), now() + make_interval(hours => p_hours), 0) returning id into v_id;
  perform public.audit('coins.gift', null, jsonb_build_object('title', left(trim(p_title), 80), 'amount', p_coins, 'hours', p_hours, 'recipients', v_n));
  return v_n;
end $$;

-- Ends a gift now. What was claimed stays.
create or replace function public.owner_end_gift(p_id bigint)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v_title text;
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  update public.quests set ends_at = now() where id = p_id and goal = 'gift' and ends_at > now() returning title into v_title;
  if v_title is null then raise exception 'quest_over'; end if;
  perform public.audit('coins.gift_ended', null, jsonb_build_object('title', v_title));
end $$;

-- All coins at a glance, for the owner: how many there are, who has how many, and how many come in and go each week.
-- Sending, gifts on posts and Coin matches only move coins from one person to another, so they don't count here.
create or replace function public.owner_coin_supply()
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
declare since timestamptz := now() - interval '30 days';
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  return (with has as (
      select coalesce(b.balance, 0) as coins
        from public.profiles p left join public.coin_balances b on b.profile_id = p.id where not p.is_bot)
    select json_build_object(
      'coins', (select coalesce(sum(coins), 0) from has),
      'holders', (select count(*) from has where coins > 0),
      'people', (select count(*) from has),
      'middle', (select coalesce(percentile_disc(0.5) within group (order by coins), 0) from has where coins > 0),
      'groups', (select json_agg(json_build_object('from', g.a, 'to', g.b, 'people', (select count(*) from has where coins >= g.a and (g.b is null or coins <= g.b))) order by g.a)
                   from (values (0::bigint, 0::bigint), (1, 99), (100, 499), (500, 999), (1000, 4999), (5000, null)) g(a, b)),
      'weeks', (select json_agg(json_build_object('week', w.d, 'made', coalesce(x.made, 0), 'gone', coalesce(x.gone, 0)) order by w.d)
                  from (select porch_private.quest_period('week') - 7 * n as d from generate_series(0, 7) n) w
                  left join (select date_trunc('week', created_at at time zone 'Asia/Dhaka')::date as d, sum(amount) filter (where kind = 'given') as made, -sum(amount) filter (where kind in ('spent', 'taken')) as gone
                               from public.coin_ledger where kind in ('given', 'spent', 'taken') and created_at > now() - interval '60 days' group by 1) x on x.d = w.d),
      'month', json_build_object(
        'made', (select coalesce(sum(amount), 0) from public.coin_ledger where kind = 'given' and created_at > since),
        'quests', (select coalesce(sum(d.coins), 0) from public.quest_done d join public.quests q on q.id = d.quest_id where q.goal <> 'gift' and d.created_at > since),
        'gifts', (select coalesce(sum(d.coins), 0) from public.quest_done d join public.quests q on q.id = d.quest_id where q.goal = 'gift' and d.created_at > since),
        'welcome', (select coalesce(sum(amount), 0) from public.coin_ledger where kind = 'given' and note = 'Welcome gift' and created_at > since),
        'shop', (select coalesce(-sum(amount), 0) from public.coin_ledger where kind = 'spent' and created_at > since),
        'taken', (select coalesce(-sum(amount), 0) from public.coin_ledger where kind = 'taken' and created_at > since))));
end $$;

-- Everybody by how many coins they have, most or fewest first, fifty at a time. Only for the owner, like a person's coins.
create or replace function public.owner_coin_people(p_from int default 0, p_least boolean default false)
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  return (select coalesce(json_agg(json_build_object('id', t.id, 'username', t.username, 'display_name', t.display_name, 'avatar_url', t.avatar_url, 'verified', t.verified, 'coins', t.coins) order by t.n), '[]')
    from (select p.id, p.username, p.display_name, p.avatar_url, p.verified, coalesce(b.balance, 0) as coins,
                 row_number() over (order by case when p_least then coalesce(b.balance, 0) else -coalesce(b.balance, 0) end, p.username) as n
            from public.profiles p left join public.coin_balances b on b.profile_id = p.id where not p.is_bot
           order by n offset greatest(coalesce(p_from, 0), 0) limit 50) t);
end $$;

revoke all on function porch_private.quest_open(public.quests, uuid), porch_private.quest_title(public.quests), porch_private.quest_period(text), porch_private.quest_owner(),
  porch_private.quest_count(public.quests, uuid, uuid) from public, anon, authenticated;
revoke all on function public.my_quests(), public.claim_quest(bigint), public.my_coins(), public.owner_quests(), public.owner_gift(text, text, int, int), public.owner_end_gift(bigint), public.owner_coin_supply(), public.owner_coin_people(int, boolean),
  public.owner_save_quest(bigint, text, text, int, int, text, boolean, timestamptz) from public, anon;
grant execute on function public.my_quests(), public.claim_quest(bigint), public.my_coins(), public.owner_quests(), public.owner_gift(text, text, int, int), public.owner_end_gift(bigint), public.owner_coin_supply(), public.owner_coin_people(int, boolean),
  public.owner_save_quest(bigint, text, text, int, int, text, boolean, timestamptz) to authenticated;

notify pgrst, 'reload schema';
