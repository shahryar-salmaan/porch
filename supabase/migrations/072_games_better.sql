-- 072: games that behave.
-- - Starting a game when you two already have one of that kind going opens that one (no doubles,
--   even when both of you tap "Play again" at once).
-- - The invitation message carries the game: [game:<id>] at the end; the app shows a card with Play.
-- - Giving up before anyone has moved cancels the game (no win, no loss).
-- - Finished games can be removed from your list (just yours; the other player keeps theirs).
-- Safe to run more than once.

alter table public.game_matches add column if not exists hidden_by uuid[] not null default '{}';
alter table public.game_matches drop constraint if exists game_matches_status_check;
alter table public.game_matches add constraint game_matches_status_check check (status in ('playing', 'won', 'draw', 'resigned', 'cancelled'));

create or replace function public.game_start(p_other uuid, p_kind text)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_id uuid; v_chat uuid; v_rematch boolean;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_kind not in ('tictactoe', 'four') then raise exception 'bad_game'; end if;
  if p_other = v_me or not public.are_friends(v_me, p_other) or public.blocked_either(v_me, p_other) then
    raise exception 'friends_only' using hint = 'You can play with your friends.';
  end if;
  -- one at a time per pair and kind: both players starting at once wait here for each other
  perform pg_advisory_xact_lock(hashtext('game:' || least(v_me, p_other)::text || greatest(v_me, p_other)::text || p_kind));
  select id into v_id from public.game_matches
   where kind = p_kind and status = 'playing'
     and ((x_id = v_me and o_id = p_other) or (x_id = p_other and o_id = v_me))
   order by created_at desc limit 1;
  if v_id is not null then return v_id; end if;
  if (select count(*) from public.game_matches where status = 'playing' and v_me in (x_id, o_id)) >= 20 then
    raise exception 'too_many_games' using hint = 'Finish a game first (at most 20 at a time).';
  end if;
  v_rematch := exists (select 1 from public.game_matches where kind = p_kind
                         and ((x_id = v_me and o_id = p_other) or (x_id = p_other and o_id = v_me)));
  insert into public.game_matches (kind, x_id, o_id, board)
  values (p_kind, v_me, p_other, repeat('.', case p_kind when 'tictactoe' then 9 else 42 end))
  returning id into v_id;
  begin
    v_chat := public.start_direct_chat(p_other);
    insert into public.messages (chat_id, sender_id, body)
    values (v_chat, v_me, '🎮 ' || case when v_rematch then 'Rematch! ' else 'Let''s play ' end
                          || case p_kind when 'tictactoe' then 'Tic-tac-toe' else 'Four in a row' end
                          || '! [game:' || v_id || ']');
  exception when others then null;    -- the game still starts if the message can't be sent
  end;
  return v_id;
end;
$$;
revoke execute on function public.game_start(uuid, text) from public, anon;
grant execute on function public.game_start(uuid, text) to authenticated;

create or replace function public.game_resign(p_match uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.game_matches;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' then return; end if;
  if g.moves = 0 then
    update public.game_matches set status = 'cancelled', updated_at = now() where id = p_match;
  else
    update public.game_matches set status = 'resigned', updated_at = now(),
      winner = case when public.owns(g.x_id) then g.o_id else g.x_id end
    where id = p_match;
  end if;
end;
$$;
revoke execute on function public.game_resign(uuid) from public, anon;
grant execute on function public.game_resign(uuid) to authenticated;

-- Remove a finished game from your list (or put it back).
create or replace function public.game_hide(p_match uuid, p_hide boolean default true)
returns void language plpgsql security definer set search_path = public as $$
declare g public.game_matches; v_me uuid;
begin
  select * into g from public.game_matches where id = p_match for update;
  if g.id is null or not (public.owns(g.x_id) or public.owns(g.o_id)) then raise exception 'not_allowed'; end if;
  if g.status = 'playing' then raise exception 'game_still_playing' using hint = 'Finish or give up the game first.'; end if;
  v_me := case when public.owns(g.x_id) then g.x_id else g.o_id end;
  update public.game_matches
     set hidden_by = case when p_hide then array(select distinct unnest(hidden_by || v_me)) else array_remove(hidden_by, v_me) end
   where id = p_match;
end;
$$;
revoke execute on function public.game_hide(uuid, boolean) from public, anon;
grant execute on function public.game_hide(uuid, boolean) to authenticated;
