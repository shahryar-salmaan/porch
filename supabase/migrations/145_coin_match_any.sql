-- 145: Coin match without a small limit, and finding someone for one.
-- - Each player can put in as much as both have (the rule games.coin_max stays, for the owner: 0 still turns it off).
--   One thousand million is the highest number, so two parts together still fit in the game's own column type.
-- - Looking for a player for a Coin match (coin_find): both say beforehand how much they want to put in at most,
--   and only people who look for a Coin match meet each other. The smaller of the two counts, and the coins go in at once.
--   If nobody makes a first move, the game is cancelled and everyone gets their own back (142).
-- - Matches where the coins went back don't count for the day.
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
    ('videos.stories_per_day',      'Videos',       'Videos in stories, a day each',     'They are deleted with the story, after 24 hours.', 5, 0, 50),
    ('videos.post_days',            'Videos',       'A post''s video stays (days)',      'Counts for videos shared from now on.', 90, 1, 365),
    ('videos.chat_days',            'Videos',       'A chat''s video stays (days)',      'Counts for videos shared from now on.', 30, 1, 365),
    ('videos.room_gb',              'Videos',       'Room for all videos (GB)',          'New ones wait when it is full, so photos always have room. All files together have 9 GB.', 6, 1, 8),
    ('games.coin_max',              'Games',        'Coins in a Coin match, each player', 'The most each player can put in. 1000000000 is as good as no limit; nobody can put in more than they have. 0 turns Coin matches off.', 1000000000, 0, 1000000000),
    ('games.coin_per_day',          'Games',        'Coin matches a day, each person', 'Matches where everyone got their coins back don''t count.', 5, 1, 1000)
$$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

-- the old small limit, if it was ever saved by hand
delete from porch_private.rules where key = 'games.coin_max' and value between 1 and 500;

create or replace function porch_private.coin_matches_left(p_profile uuid)
returns int language sql stable security definer set search_path = '' as $$
  select greatest(0, public.rule('games.coin_per_day') - (select greatest(0, count(*) filter (where kind = 'match_in') - count(*) filter (where kind = 'match_back'))::int
    from public.coin_ledger where profile_id = p_profile and kind in ('match_in', 'match_back') and created_at > now() - interval '1 day'));
$$;
revoke all on function porch_private.coin_matches_left(uuid) from public, anon, authenticated;

alter table public.game_queue add column if not exists coins int not null default 0;    -- the most they want to put in; 0 = a normal game

-- 141's search, now also with coins.
create or replace function porch_private.game_look(p_kind text, p_new boolean, p_coins int)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_row public.game_queue; v_other uuid; v_first uuid; v_second uuid; v_id uuid; v_coins int := 0; p uuid;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind is null or p_kind not in ('tictactoe', 'four', 'chess', 'ludo') then raise exception 'bad_game'; end if;
  if p_coins < 0 or p_coins > public.rule('games.coin_max') then raise exception 'bad_amount'; end if;
  -- one search at a time per game, so two people can't both take the same third one
  perform pg_advisory_xact_lock(hashtext('game_find:' || p_kind));
  select * into v_row from public.game_queue where profile_id = v_me for update;
  if v_row.match_id is not null and v_row.kind = p_kind and (v_row.coins > 0) = (p_coins > 0) and not p_new then return v_row.match_id; end if;
  if (select count(*) from public.game_matches where quick and status = 'playing' and v_me in (x_id, o_id))
     + (select count(*) from public.ludo_games where quick and status = 'playing' and players @> array[v_me] and not (v_me = any (out_players))) >= 5 then
    raise exception 'too_many_games' using hint = 'Finish one of your quick matches first (at most 5 at a time).';
  end if;
  if p_coins > 0 then
    if p_kind = 'chess' then raise exception 'coin_match_no' using hint = 'A Coin match is not possible in this game.'; end if;
    if porch_private.coin_matches_left(v_me) = 0 then raise exception 'coin_match_enough' using hint = 'That was enough Coin matches for today.'; end if;
    if coalesce((select balance from public.coin_balances where profile_id = v_me), 0) < p_coins then raise exception 'not_enough_coins'; end if;
  end if;
  delete from public.game_queue where seen_at < now() - interval '1 hour';

  select q.profile_id, least(q.coins, p_coins) into v_other, v_coins from public.game_queue q
   where q.kind = p_kind and q.match_id is null and q.profile_id <> v_me
     and q.seen_at > now() - interval '12 seconds'
     and not public.blocked_either(v_me, q.profile_id)
     and not exists (select 1 from public.profile_owners a where a.profile_id = q.profile_id and a.owner_id = auth.uid())
     and not exists (select 1 from public.profile_owners a join public.banned_accounts b on b.owner_id = a.owner_id
                      where a.profile_id = q.profile_id and (b.until is null or b.until > now()))
     -- someone looking for a Coin match only meets someone who is too, and who still has the coins
     and (q.coins > 0) = (p_coins > 0)
     and (p_coins = 0 or (porch_private.coin_matches_left(q.profile_id) > 0
          and coalesce((select b.balance from public.coin_balances b where b.profile_id = q.profile_id), 0) >= least(q.coins, p_coins)))
   order by least(q.coins, p_coins) desc, q.since limit 1 for update of q skip locked;

  if v_other is null then
    insert into public.game_queue (profile_id, kind, coins) values (v_me, p_kind, p_coins)
    on conflict (profile_id) do update set
      since = case when p_new or game_queue.kind <> excluded.kind or (game_queue.coins > 0) <> (excluded.coins > 0) or game_queue.match_id is not null
                        or game_queue.seen_at < now() - interval '12 seconds' then now() else game_queue.since end,
      kind = excluded.kind, coins = excluded.coins, seen_at = now(), match_id = null;
    return null;
  end if;

  -- who starts is luck
  if random() < 0.5 then v_first := v_me; v_second := v_other; else v_first := v_other; v_second := v_me; end if;
  if p_kind = 'ludo' then
    insert into public.ludo_games (players, seats, pieces, created_by, quick, coins, coins_state, coins_by)
    values (array[v_first, v_second], array[0, 2], array_fill(-1, array[8]), v_me, true,
            v_coins, case when v_coins > 0 then 'on' end, case when v_coins > 0 then v_me end) returning id into v_id;
  else
    insert into public.game_matches (kind, x_id, o_id, board, quick, coins, coins_state, coins_by)
    values (p_kind, v_first, v_second, case p_kind when 'tictactoe' then repeat('.', 9) when 'four' then repeat('.', 42)
                                         else 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1' end, true,
            v_coins, case when v_coins > 0 then 'on' end, case when v_coins > 0 then v_me end) returning id into v_id;
  end if;
  if v_coins > 0 then
    -- both already said how much they want to put in: the smaller of the two counts (rows locked in the same order as send_coins)
    perform 1 from public.coin_balances where profile_id in (v_me, v_other) order by profile_id for update;
    foreach p in array array[v_me, v_other] loop
      perform porch_private.coin_move(p, -v_coins, 'match_in', case when p = v_me then v_other else v_me end, '', null);
    end loop;
  end if;
  update public.game_queue set match_id = v_id where profile_id = v_other;
  insert into public.game_queue (profile_id, kind, coins, match_id) values (v_me, p_kind, p_coins, v_id)
  on conflict (profile_id) do update set kind = excluded.kind, coins = excluded.coins, match_id = excluded.match_id, seen_at = now();
  return v_id;
end;
$$;
revoke all on function porch_private.game_look(text, boolean, int) from public, anon, authenticated;

create or replace function public.game_find(p_kind text, p_new boolean default false)
returns uuid language sql security definer set search_path = '' as $$ select porch_private.game_look(p_kind, coalesce(p_new, false), 0) $$;
revoke execute on function public.game_find(text, boolean) from public, anon;
grant execute on function public.game_find(text, boolean) to authenticated;

-- The same for a Coin match: p_most is what you want to put in at most.
create or replace function public.coin_find(p_kind text, p_most int, p_new boolean default false)
returns uuid language plpgsql security definer set search_path = '' as $$
begin
  if p_most is null or p_most < 1 then raise exception 'bad_amount'; end if;
  return porch_private.game_look(p_kind, coalesce(p_new, false), p_most);
end;
$$;
revoke execute on function public.coin_find(text, int, boolean) from public, anon;
grant execute on function public.coin_find(text, int, boolean) to authenticated;

notify pgrst, 'reload schema';
