-- 120: Coins sent to someone show in the chat too, as a card both people see ("Sent 50 Porch coins").
-- Only send_coins can make such a message, so nobody can fake one, and its words can't be edited.
-- Safe to run again.
begin;

alter table public.messages add column if not exists coins jsonb;   -- {"amount": 50, "to": profile id, "note": "…"}

create or replace function public.messages_coins_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    if new.coins is not null and coalesce(current_setting('porch.coins_message', true), '') <> 'on' then raise exception 'not_allowed'; end if;
    return new;
  end if;
  if new.deleted_at is not null then new.coins := null;   -- only the card goes; the coins and their history stay
  else
    new.coins := old.coins;
    if old.coins is not null and new.body is distinct from old.body then raise exception 'not_allowed'; end if;
  end if;
  return new;
end;
$$;
revoke all on function public.messages_coins_guard() from public, anon, authenticated;
drop trigger if exists messages_coins_guard on public.messages;
create trigger messages_coins_guard before insert or update on public.messages for each row execute function public.messages_coins_guard();

-- Puts the card in a chat. Which chat: the group it was sent from (if both are in it), otherwise the chat of the two:
-- the one they have, or a new one for friends. True when the message itself tells the person, so no second notice is needed.
create or replace function porch_private.coin_message(p_from uuid, p_to uuid, p_amount bigint, p_note text, p_chat uuid, p_request uuid)
returns boolean language plpgsql security definer set search_path = public as $$
declare v_chat uuid; v_group boolean := false; v_note text := left(trim(coalesce(p_note, '')), 100);
begin
  select c.id into v_chat from public.chats c where c.id = p_chat and c.kind = 'group'
     and exists (select 1 from public.chat_members a where a.chat_id = c.id and a.profile_id = p_from)
     and exists (select 1 from public.chat_members b where b.chat_id = c.id and b.profile_id = p_to);
  v_group := v_chat is not null;
  if not v_group then
    select id into v_chat from public.chats
     where direct_key = least(p_from::text, p_to::text) || ':' || greatest(p_from::text, p_to::text);
    if v_chat is null and public.are_friends(p_from, p_to) then v_chat := public.start_direct_chat(p_to); end if;
    -- a message request nobody answered yet: the notice tells them instead
    if v_chat is null or exists (select 1 from public.chat_members where chat_id = v_chat and request_state <> 'open') then return false; end if;
  end if;
  if not public.can_send(v_chat, p_from) or public.is_restricted(p_from, 'messages') then return false; end if;
  perform set_config('porch.coins_message', 'on', true);
  insert into public.messages (chat_id, sender_id, body, client_id, coins) values (v_chat, p_from,
    '🪙 Sent ' || p_amount || case when p_amount = 1 then ' Porch coin' else ' Porch coins' end
      || case when v_group then ' to ' || (select display_name from public.profiles where id = p_to) else '' end
      || case when v_note <> '' then E'\n' || v_note else '' end,
    p_request, jsonb_build_object('amount', p_amount, 'to', p_to, 'note', v_note));
  perform set_config('porch.coins_message', '', true);
  return not v_group
     and not exists (select 1 from public.chat_members where chat_id = v_chat and profile_id = p_to and muted_until > now())
     and not exists (select 1 from public.ignored_chats where chat_id = v_chat and profile_id = p_to);
exception when others then
  -- the coins matter more than the card: they still go, and the notice tells the person
  perform set_config('porch.coins_message', '', true);
  return false;
end;
$$;
revoke all on function porch_private.coin_message(uuid, uuid, bigint, text, uuid, uuid) from public, anon, authenticated;

-- As in 108, plus the card. p_chat is the chat it was sent from; apps from before this send without it.
drop function if exists public.send_coins(uuid, bigint, text, uuid);
create or replace function public.send_coins(p_to uuid, p_amount bigint, p_note text, p_request uuid, p_chat uuid default null)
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
    if not porch_private.coin_message(v_me, p_to, p_amount, p_note, p_chat, p_request) then
      perform porch_private.coin_notice(p_to, v_me, null, 'You got ' || p_amount || case when p_amount = 1 then ' Porch coin' else ' Porch coins' end,
      (select display_name from public.profiles where id = v_me) || ' sent you coins.'
        || case when trim(coalesce(p_note, '')) <> '' then E'\n\n"' || left(trim(p_note), 100) || '"' else '' end);
    end if;
  end if;
  return (select balance from public.coin_balances where profile_id = v_me);
end;
$$;
revoke all on function public.send_coins(uuid, bigint, text, uuid, uuid) from public, anon;
grant execute on function public.send_coins(uuid, bigint, text, uuid, uuid) to authenticated;

commit;
notify pgrst, 'reload schema';
