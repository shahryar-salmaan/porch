-- 108: notifications about coins get their own kind, so the app can show the sender's picture and a coin,
-- and open the coins page (or the post that got the gift). Safe to re-run.
-- Older apps keep showing them as before. Coins from the Porch team never say which staff member gave them.
alter table public.notices drop constraint if exists notices_kind_check;
alter table public.notices add constraint notices_kind_check
  check (kind in ('message', 'post_removed', 'comment_removed', 'message_removed', 'story_removed', 'coins'));

-- p_from: the person who sent them, or null when it's the Porch team. p_post: the post that got them.
create or replace function porch_private.coin_notice(p_to uuid, p_from uuid, p_post bigint, p_title text, p_body text)
returns void language plpgsql security definer set search_path = public as $$
declare v_id bigint := public.give_notice(p_to, 'coins', p_title, p_body);
begin
  update public.notifications set actor_id = coalesce(p_from, actor_id), post_id = p_post where notice_id = v_id;
end;
$$;
revoke all on function porch_private.coin_notice(uuid, uuid, bigint, text, text) from public, anon, authenticated;

-- The three ways coins move, exactly as before except for the notice they send.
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
    perform porch_private.coin_notice(p_to, v_me, null, 'You got ' || p_amount || case when p_amount = 1 then ' Porch coin' else ' Porch coins' end,
      (select display_name from public.profiles where id = v_me) || ' sent you coins.'
        || case when trim(coalesce(p_note, '')) <> '' then E'\n\n"' || left(trim(p_note), 100) || '"' else '' end);
  end if;
  return (select balance from public.coin_balances where profile_id = v_me);
end;
$$;
revoke all on function public.send_coins(uuid, bigint, text, uuid) from public, anon;
grant execute on function public.send_coins(uuid, bigint, text, uuid) to authenticated;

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
    perform porch_private.coin_notice(r.author_id, v_me, p_post, 'Your post got ' || p_amount || case when p_amount = 1 then ' coin' else ' coins' end,
      (select display_name from public.profiles where id = v_me) || ' gave coins to your post.'
        || case when v_text <> '' then E'\n\n"' || left(v_text, 120) || case when char_length(v_text) > 120 then '…' else '' end || '"' else '' end);
  end if;
  return public.post_gift_info(p_post);
end;
$$;
revoke all on function public.gift_post(bigint, bigint, uuid) from public, anon;
grant execute on function public.gift_post(bigint, bigint, uuid) to authenticated;

create or replace function public.owner_give_coins(p_to uuid, p_amount bigint, p_note text, p_request uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_request is null or p_amount is null or p_amount = 0 or abs(p_amount) > 1000000 then raise exception 'bad_amount'; end if;
  if not exists (select 1 from public.profiles where id = p_to and not is_bot) then raise exception 'not_allowed'; end if;
  perform pg_advisory_xact_lock(hashtextextended(p_request::text, 97));
  if exists (select 1 from public.coin_ledger where profile_id = p_to and request_id = p_request) then return; end if;
  perform porch_private.coin_move(p_to, p_amount, case when p_amount > 0 then 'given' else 'taken' end, null, p_note, p_request);
  perform public.audit(case when p_amount > 0 then 'coins.given' else 'coins.taken' end, p_to, jsonb_build_object('amount', abs(p_amount), 'note', left(trim(coalesce(p_note, '')), 100)));
  if not public.owns(p_to) then
    perform porch_private.coin_notice(p_to, null, null, case when p_amount > 0 then 'You got ' || p_amount || ' Porch coins' else abs(p_amount) || ' Porch coins were taken back' end,
      case when p_amount > 0 then 'A gift from the Porch team.' else 'The Porch team took these coins back.' end
        || case when trim(coalesce(p_note, '')) <> '' then E'\n\n"' || left(trim(p_note), 100) || '"' else '' end);
  end if;
end;
$$;
revoke all on function public.owner_give_coins(uuid, bigint, text, uuid) from public, anon;
grant execute on function public.owner_give_coins(uuid, bigint, text, uuid) to authenticated;

-- Notices already sent: the history row saved in the same moment says who it was.
update public.notifications f set actor_id = coalesce(l.other, f.actor_id), post_id = l.post_id
  from public.notices n join public.coin_ledger l on l.profile_id = n.profile_id and l.created_at = n.created_at and l.kind in ('received', 'given', 'taken')
 where f.notice_id = n.id and n.kind = 'message' and n.title ~ '^(You got|Your post got) \d+ (Porch )?coins?$|^\d+ Porch coins were taken back$';
update public.notices n set kind = 'coins'
 where n.kind = 'message' and n.title ~ '^(You got|Your post got) \d+ (Porch )?coins?$|^\d+ Porch coins were taken back$'
   and exists (select 1 from public.coin_ledger l where l.profile_id = n.profile_id and l.created_at = n.created_at);
