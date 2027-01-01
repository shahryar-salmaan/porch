-- Porch 163: a Ludo Coin match can't be cancelled for the coins once the dice were rolled.
-- Before, "Cancel game" gave both their coins back until the first PIECE moved: someone who saw the other roll
-- a six could take their coins home. Now the first roll counts as the start. And who has rolled and then stops
-- playing loses like after any other move; who never came at all still gets their coins back.
-- (The error is one that apps already installed know: "The game has already started.")
-- Games without coins stay as they were. Safe to run more than once.
begin;

-- which players have rolled at least once: one bit for each (1, 2, 4, 8)
alter table public.ludo_games add column if not exists rolled int not null default 0;

create or replace function porch_private.ludo_rolled()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  if new.last_by is not null then new.rolled := old.rolled | (1 << new.last_by); end if;
  return new;
end;
$$;
revoke all on function porch_private.ludo_rolled() from public, anon, authenticated;
drop trigger if exists ludo_rolled on public.ludo_games;
create trigger ludo_rolled before update of last_by on public.ludo_games for each row execute function porch_private.ludo_rolled();

create or replace function public.ludo_leave(p_game uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.ludo_games; v_me uuid; v_left uuid[];
begin
  select * into g from public.ludo_games where id = p_game for update;
  select p into v_me from unnest(g.players) p where public.owns(p) limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status <> 'playing' or v_me = any (g.out_players) then return; end if;
  if g.moves = 0 and g.coins_state = 'on' and (g.rolled <> 0 or g.last_roll is not null) then
    raise exception 'coin_match_late' using hint = 'The dice are rolled, so this Coin match has started. You can leave after the first piece moves, and then the other player wins the coins.';
  end if;
  if g.moves = 0 then
    update public.ludo_games set status = 'cancelled', updated_at = now() where id = p_game;
    return;
  end if;
  g.out_players := g.out_players || v_me;
  v_left := array(select p from unnest(g.players) p where not (p = any (g.out_players)));
  update public.ludo_games set
    out_players = g.out_players, updated_at = now(),
    status = case when cardinality(v_left) = 1 then 'won' else 'playing' end,
    winner = case when cardinality(v_left) = 1 then v_left[1] end,
    dice = case when g.players[g.turn + 1] = v_me then null else g.dice end,
    sixes = case when g.players[g.turn + 1] = v_me then 0 else g.sixes end,
    turn = case when g.players[g.turn + 1] = v_me then public.ludo_next(g, g.turn) else g.turn end
  where id = p_game;
end;
$$;

create or replace function public.game_claim(p_game uuid)
returns void language plpgsql security definer set search_path = public as $$
declare g public.game_matches; l public.ludo_games; v_me uuid; v_void boolean;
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
  -- with coins, someone who has rolled was here: stopping then is losing
  v_void := l.moves < 2 and not (l.coins_state is not distinct from 'on' and l.rolled & (1 << l.turn) <> 0);
  update public.ludo_games set status = case when v_void then 'cancelled' else 'won' end,
    winner = case when v_void then null else v_me end,
    out_players = l.out_players || l.players[l.turn + 1], updated_at = now() where id = p_game;
end;
$$;

revoke all on function public.ludo_leave(uuid), public.game_claim(uuid) from public, anon;
grant execute on function public.ludo_leave(uuid), public.game_claim(uuid) to authenticated;

commit;
