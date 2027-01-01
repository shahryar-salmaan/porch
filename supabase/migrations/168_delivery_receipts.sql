begin;
-- 168: Avoid re-reading the newest message to advance a delivery receipt.
set local lock_timeout = '1s';
CREATE OR REPLACE FUNCTION public.mark_delivered()
 RETURNS void
 LANGUAGE sql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  -- One viewer and at most one newer message per open membership.
  -- Keep the historical max(id) semantics, including removed and system messages.
  with viewer as materialized (select public.me() as profile_id),
  advances as materialized (
    select c.id,newest.last_id from public.chat_members c
    cross join lateral (
      select m.id as last_id from public.messages m
      where m.chat_id = c.chat_id and m.id > c.last_delivered_id
      order by m.id desc limit 1
    ) newest
    where c.profile_id = (select profile_id from viewer) and c.request_state = 'open'
  )
  update public.chat_members cm
     set last_delivered_id = a.last_id
    from advances a
   where cm.id = a.id and cm.profile_id = (select profile_id from viewer)
     and cm.request_state = 'open'
     -- Recheck after any concurrent update. Never move delivery backwards.
     and cm.last_delivered_id < a.last_id;
$function$;
revoke all on function public.mark_delivered() from public, anon;
grant execute on function public.mark_delivered() to authenticated;
commit;
