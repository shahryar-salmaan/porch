-- 142: Coin match. Two players each put the same Porch coins into a game; the winner takes both parts.
-- Coins are points, not money (097), and stay that way: nothing is bought or cashed out.
-- - With one friend, or with the person a Quick match found; only before the first move, and only when the other says yes.
-- - Only in games where the database itself is the referee (tic-tac-toe, four in a row, Ludo for two).
--   Not chess: there the app says who won, and that could be faked.
-- - A draw or a cancelled game gives everyone their own coins back.
-- - Someone who stops playing (a day with a friend, five minutes in a Quick match) can't keep the coins locked (game_claim).
-- - The owner sets the most per match and per day, and can turn it off (staff tools, Rules).
-- Safe to run more than once.

create or replace function porch_private.rule_catalog()
returns table (key text, grp text, label text, help text, def integer, min_value integer, max_value integer)
language sql immutable set search_path = '' as $$
  values
    ('signup.open',                 'Sign-up',      'New sign-ups open',                 '1 = open, 0 = paused (for example during a spam attack). People who already have an account can still sign in.', 1, 0, 1),
    ('signup.per_hour',             'Sign-up',      'New accounts per network, per hour', 'Many phones in Bangladesh share one network address, so keep this above 1.', 3, 1, 100),
    ('signup.per_day',              'Sign-up',      'New accounts per network, per day',  '', 10, 1, 500),
    ('new.age_hours',               'New accounts', 'An account counts as new for (hours)', 'New accounts get the limits below. 0 turns this off.', 24, 0, 720),
    ('new.posts_per_hour',          'New accounts', 'Posts per hour (new accounts)',      '0 = no limit.', 20, 0, 1000),
    ('new.comments_per_hour',       'New accounts', 'Comments per hour (new accounts)',   '0 = no limit.', 200, 0, 5000),
    ('new.friend_requests_per_hour','New accounts', 'Friend requests per hour (new accounts)', 'Spam accounts often send many friend requests first. 0 = no limit.', 40, 0, 1000),
    ('new.messages_per_minute',     'New accounts', 'Messages per minute (new accounts)', '0 = no limit.', 60, 0, 1000),
    ('posts.per_hour',              'Everyone',     'Posts per hour',                    'Only stops scripts; 0 = no limit.', 100, 0, 1000),
    ('comments.per_hour',           'Everyone',     'Comments per hour',                 'Only stops scripts; 0 = no limit.', 1000, 0, 5000),
    ('messages.per_minute',         'Everyone',     'Messages per minute',               'Two a second: only stops scripts; 0 = no limit.', 120, 0, 1000),
    ('friend_requests.per_hour',    'Everyone',     'Friend requests per hour',          'Only stops scripts; 0 = no limit.', 200, 0, 1000),
    ('follows.per_hour',            'Everyone',     'Follows per hour',                  'Only stops scripts; 0 = no limit.', 500, 0, 5000),
    ('reports.per_hour',            'Everyone',     'Reports per hour',                  'Only stops scripts; 0 = no limit.', 100, 0, 1000),
    -- 139: videos live only at Cloudflare, and each one is deleted by itself on its last day
    ('videos.on',                   'Videos',       'Sharing videos',                    'Turn off to stop new videos. Those already shared stay until their last day.', 1, 0, 1),
    ('videos.posts_per_day',        'Videos',       'Videos on posts, a day each',       '', 3, 1, 50),
    ('videos.chats_per_day',        'Videos',       'Videos in chats, a day each',       '', 10, 1, 100),
    ('videos.post_days',            'Videos',       'A post''s video stays (days)',      'Counts for videos shared from now on.', 90, 1, 365),
    ('videos.chat_days',            'Videos',       'A chat''s video stays (days)',      'Counts for videos shared from now on.', 30, 1, 365),
    ('videos.room_gb',              'Videos',       'Room for all videos (GB)',          'New ones wait when it is full, so photos always have room. All files together have 9 GB.', 6, 1, 8),
    ('games.coin_max',              'Games',        'Coins in a Coin match, each player', 'The most each player can put in. 0 turns Coin matches off.', 50, 0, 500),
    ('games.coin_per_day',          'Games',        'Coin matches a day, each person', '', 5, 1, 50)
$$;

alter table public.game_matches add column if not exists coins int not null default 0;        -- what each player puts in
alter table public.game_matches add column if not exists coins_state text;                     -- asked, on, won, back
alter table public.game_matches add column if not exists coins_by uuid;                        -- who asked
alter table public.ludo_games add column if not exists coins int not null default 0;
alter table public.ludo_games add column if not exists coins_state text;
alter table public.ludo_games add column if not exists coins_by uuid;
alter table public.coin_ledger drop constraint if exists coin_ledger_kind_check;
alter table public.coin_ledger add constraint coin_ledger_kind_check
  check (kind in ('sent', 'received', 'given', 'taken', 'spent', 'match_in', 'match_won', 'match_back'));

-- What the apps show before asking: the most each may put in (0 = off) and how many matches are left today.
create or replace function porch_private.coin_matches_left(p_profile uuid)
returns int language sql stable security definer set search_path = '' as $$
  select greatest(0, public.rule('games.coin_per_day') - (select count(*)::int from public.coin_ledger
    where profile_id = p_profile and kind = 'match_in' and created_at > now() - interval '1 day'));
$$;
revoke all on function porch_private.coin_matches_left(uuid) from public, anon, authenticated;

create or replace function public.coin_match_info()
returns json language sql stable security definer set search_path = '' as $$
  select json_build_object('most', public.rule('games.coin_max'), 'left', porch_private.coin_matches_left(public.me()),
    'balance', coalesce((select balance from public.coin_balances where profile_id = public.me()), 0));
$$;
revoke all on function public.coin_match_info() from public, anon;
grant execute on function public.coin_match_info() to authenticated;

-- Ask (p_amount), take your question back (0), or answer the other's (p_yes).
create or replace function public.coin_match(p_game uuid, p_amount int default null, p_yes boolean default null)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_other uuid; g record; v_ludo boolean := false; p uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select id, kind, x_id as a, o_id as b, moves, status, quick, 2 as many, coins, coins_state, coins_by into g
    from public.game_matches where id = p_game for update;
  if not found then
    v_ludo := true;
    select id, 'ludo'::text as kind, players[1] as a, players[2] as b, moves + (last_roll is not null)::int as moves, status,
           quick, cardinality(players) as many, coins, coins_state, coins_by into g
      from public.ludo_games where id = p_game for update;
  end if;
  if g.id is null or v_me not in (g.a, g.b) then raise exception 'not_allowed'; end if;
  v_other := case when g.a = v_me then g.b else g.a end;
  if g.kind = 'chess' or g.many <> 2 then raise exception 'coin_match_no' using hint = 'A Coin match is not possible in this game.'; end if;
  if g.status <> 'playing' or g.moves > 0 or g.coins_state = 'on' then raise exception 'coin_match_late' using hint = 'The game has already started.'; end if;

  if p_yes is null then
    if p_amount = 0 and g.coins_by = v_me then
      if v_ludo then update public.ludo_games set coins = 0, coins_state = null, coins_by = null where id = p_game;
      else update public.game_matches set coins = 0, coins_state = null, coins_by = null where id = p_game; end if;
      return;
    end if;
    if p_amount is null or p_amount < 1 or p_amount > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  elsif not p_yes then
    if g.coins_state = 'asked' then
      if v_ludo then update public.ludo_games set coins = 0, coins_state = null, coins_by = null where id = p_game;
      else update public.game_matches set coins = 0, coins_state = null, coins_by = null where id = p_game; end if;
    end if;
    return;
  else
    -- the amount you say yes to must be the one you saw
    if g.coins_state is distinct from 'asked' or g.coins_by = v_me or p_amount is distinct from g.coins then
      raise exception 'coin_match_changed' using hint = 'The question changed. Look again.';
    end if;
    if g.coins > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  end if;

  if not (g.quick or public.are_friends(v_me, v_other)) or public.blocked_either(v_me, v_other)
     or exists (select 1 from public.profile_owners x where x.profile_id = v_other and x.owner_id = auth.uid()) then
    raise exception 'coin_match_no' using hint = 'A Coin match is not possible in this game.';
  end if;
  if porch_private.coin_matches_left(v_me) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;

  if p_yes is null then
    if coalesce((select balance from public.coin_balances where profile_id = v_me), 0) < p_amount then raise exception 'not_enough_coins'; end if;
    if v_ludo then update public.ludo_games set coins = p_amount, coins_state = 'asked', coins_by = v_me where id = p_game;
    else update public.game_matches set coins = p_amount, coins_state = 'asked', coins_by = v_me where id = p_game; end if;
    return;
  end if;
  if porch_private.coin_matches_left(v_other) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;
  -- both rows locked in the same order as send_coins, so nothing gets stuck
  insert into public.coin_balances (profile_id) select x from unnest(array[v_me, v_other]) x order by x on conflict do nothing;
  perform 1 from public.coin_balances where profile_id in (v_me, v_other) order by profile_id for update;
  foreach p in array array[v_me, v_other] loop
    perform porch_private.coin_move(p, -g.coins, 'match_in', case when p = v_me then v_other else v_me end, '', null);
  end loop;
  if v_ludo then update public.ludo_games set coins_state = 'on' where id = p_game;
  else update public.game_matches set coins_state = 'on' where id = p_game; end if;
end;
$$;
revoke all on function public.coin_match(uuid, int, boolean) from public, anon;
grant execute on function public.coin_match(uuid, int, boolean) to authenticated;

-- The game ended, whichever way: the coins go out in the same moment, once.
create or replace function porch_private.coin_match_pay(p_a uuid, p_b uuid, p_coins int, p_winner uuid)
returns void language plpgsql security definer set search_path = public as $$
declare p uuid;
begin
  -- a profile that is being deleted can't get coins; then its own part is gone with it
  perform 1 from public.coin_balances where profile_id in (p_a, p_b) order by profile_id for update;
  if p_winner is not null then
    if exists (select 1 from public.profiles where id = p_winner) then
      perform porch_private.coin_move(p_winner, 2 * p_coins, 'match_won',
        (select id from public.profiles where id = case when p_winner = p_a then p_b else p_a end), '', null);
    end if;
    return;
  end if;
  foreach p in array array[p_a, p_b] loop
    if exists (select 1 from public.profiles where id = p) then
      perform porch_private.coin_move(p, p_coins, 'match_back', (select id from public.profiles where id = case when p = p_a then p_b else p_a end), '', null);
    end if;
  end loop;
end;
$$;
revoke all on function porch_private.coin_match_pay(uuid, uuid, int, uuid) from public, anon, authenticated;

create or replace function porch_private.coin_match_over()
returns trigger language plpgsql security definer set search_path = public as $$
declare r record; v_a uuid; v_b uuid; v_winner uuid;
begin
  if tg_op = 'DELETE' then r := old; else r := new; end if;
  if tg_table_name = 'ludo_games' then v_a := r.players[1]; v_b := r.players[2]; else v_a := r.x_id; v_b := r.o_id; end if;
  if tg_op = 'UPDATE' then
    if new.coins_state = 'asked' and (new.status <> 'playing') then new.coins_state := null; new.coins := 0; end if;
    if new.coins_state is distinct from 'on' or new.status = 'playing' then return new; end if;
    v_winner := case when new.status in ('won', 'resigned') then new.winner end;
    new.coins_state := case when v_winner is null then 'back' else 'won' end;
    perform porch_private.coin_match_pay(v_a, v_b, new.coins, v_winner);
    return new;
  end if;
  if old.coins_state = 'on' then perform porch_private.coin_match_pay(v_a, v_b, old.coins, null); end if;
  return old;
end;
$$;
revoke all on function porch_private.coin_match_over() from public, anon, authenticated;
drop trigger if exists coin_match_over on public.game_matches;
create trigger coin_match_over before update of status or delete on public.game_matches for each row execute function porch_private.coin_match_over();
drop trigger if exists coin_match_over on public.ludo_games;
create trigger coin_match_over before update of status or delete on public.ludo_games for each row execute function porch_private.coin_match_over();

-- As in 141, and for Coin matches too: no move for five minutes in a Quick match, a whole day with a friend.
create or replace function public.game_claim(p_game uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.game_matches; l public.ludo_games; v_me uuid;
begin
  select * into g from public.game_matches where id = p_game and (quick or coins_state = 'on') for update;
  if g.id is not null then
    v_me := case when public.owns(g.x_id) then g.x_id when public.owns(g.o_id) then g.o_id end;
    if v_me is null then raise exception 'not_allowed'; end if;
    if g.status <> 'playing' then return; end if;
    if (case g.turn when 'x' then g.x_id else g.o_id end) = v_me or g.updated_at > now() - (case when g.quick and g.coins_state = 'on' then interval '5 minutes' when g.quick then interval '2 minutes' else interval '1 day' end) then
      raise exception 'too_early' using hint = 'They still have time to move.';
    end if;
    update public.game_matches set status = case when g.moves < 2 then 'cancelled' else 'resigned' end,
      winner = case when g.moves < 2 then null else v_me end, updated_at = now() where id = p_game;
    return;
  end if;
  select * into l from public.ludo_games where id = p_game and (quick or coins_state = 'on') for update;
  select p into v_me from unnest(l.players) p where public.owns(p) limit 1;
  if l.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if l.status <> 'playing' then return; end if;
  if l.players[l.turn + 1] = v_me or l.updated_at > now() - (case when l.quick and l.coins_state = 'on' then interval '5 minutes' when l.quick then interval '2 minutes' else interval '1 day' end) then
    raise exception 'too_early' using hint = 'They still have time to move.';
  end if;
  update public.ludo_games set status = case when l.moves < 2 then 'cancelled' else 'won' end,
    winner = case when l.moves < 2 then null else v_me end,
    out_players = l.out_players || l.players[l.turn + 1], updated_at = now() where id = p_game;
end;
$$;
revoke execute on function public.game_claim(uuid) from public, anon;
grant execute on function public.game_claim(uuid) to authenticated;

notify pgrst, 'reload schema';
