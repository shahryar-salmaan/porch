-- 106: coins can be sent to anyone, not only friends (the owner's decision, 23 December 2026). Safe to re-run.
-- Still refused: yourself, bots, and anyone who blocked you or whom you blocked.

-- Send coins to anyone. Gives back the new balance. p_request: made by the app, so a retry can't send twice.
create or replace function public.send_coins(p_to uuid, p_amount bigint, p_note text, p_request uuid)
returns bigint language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_request is null or p_amount is null or p_amount < 1 or p_amount > 100000 then raise exception 'bad_amount'; end if;
  -- both people's rows, always locked in the same order, so two sends at once can't get stuck
  insert into public.coin_balances (profile_id) select x from unnest(array[v_me, p_to]) x
    where exists (select 1 from public.profiles p where p.id = x) order by x on conflict do nothing;
  perform 1 from public.coin_balances where profile_id in (v_me, p_to) order by profile_id for update;
  if not exists (select 1 from public.coin_ledger where profile_id = v_me and request_id = p_request) then
    if p_to is null or p_to = v_me or public.blocked_either(v_me, p_to)
       or not exists (select 1 from public.profiles where id = p_to and not is_bot) then raise exception 'coins_cant_send'; end if;
    if not public.are_friends(v_me, p_to) then
      -- a note is a message: it follows the person's own "who can message me"
      if trim(coalesce(p_note, '')) <> '' and not public.can_reach(v_me, p_to) then raise exception 'coins_note_closed'; end if;
      -- each send tells the person, so nobody can keep pinging a stranger
      if (select count(*) from public.coin_ledger where profile_id = v_me and other = p_to and kind = 'sent' and post_id is null and created_at > now() - interval '1 day') >= 5 then
        raise exception 'rate_limited' using hint = 'coins';
      end if;
    end if;
    if (select count(*) from public.coin_ledger where profile_id = v_me and kind = 'sent' and created_at > now() - interval '1 day') >= 50 then
      raise exception 'rate_limited' using hint = 'coins';
    end if;
    perform porch_private.coin_move(v_me, -p_amount, 'sent', p_to, p_note, p_request);
    perform porch_private.coin_move(p_to, p_amount, 'received', v_me, p_note, null);
    perform public.give_notice(p_to, 'message', 'You got ' || p_amount || case when p_amount = 1 then ' Porch coin' else ' Porch coins' end,
      (select display_name from public.profiles where id = v_me) || ' sent you coins.'
        || case when trim(coalesce(p_note, '')) <> '' then E'\n\n"' || left(trim(p_note), 100) || '"' else '' end);
  end if;
  return (select balance from public.coin_balances where profile_id = v_me);
end;
$$;
revoke all on function public.send_coins(uuid, bigint, text, uuid) from public, anon;
grant execute on function public.send_coins(uuid, bigint, text, uuid) to authenticated;
