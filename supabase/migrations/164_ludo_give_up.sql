-- Porch 164: giving up a Ludo Coin match right after the dice were rolled: the game ends at once and the other
-- player gets the coins. A function of its own, because older apps say "Cancel game" there and would take
-- someone's coins without having said so (for them ludo_leave says "The game has already started", 163).
-- In every other case it does what ludo_leave does. Safe to run more than once.
begin;

create or replace function public.ludo_give_up(p_game uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare g public.ludo_games; v_me uuid;
begin
  select * into g from public.ludo_games where id = p_game for update;
  select p into v_me from unnest(g.players) p where public.owns(p) limit 1;
  if g.id is null or v_me is null then raise exception 'not_allowed'; end if;
  if g.status = 'playing' and g.moves = 0 and g.coins_state = 'on' and cardinality(g.players) = 2 and (g.rolled <> 0 or g.last_roll is not null) then
    update public.ludo_games set status = 'won', winner = (select p from unnest(g.players) p where p <> v_me),
      out_players = g.out_players || v_me, dice = null, sixes = 0, updated_at = now() where id = p_game;
    return;
  end if;
  perform public.ludo_leave(p_game);
end;
$$;
revoke all on function public.ludo_give_up(uuid) from public, anon;
grant execute on function public.ludo_give_up(uuid) to authenticated;

commit;
