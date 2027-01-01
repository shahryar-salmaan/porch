begin;
-- 169: Reuse the device lookup for filtering and for the push payload.
set local lock_timeout = '1s';
CREATE OR REPLACE FUNCTION public.push_message_facts(p_message bigint)
 RETURNS jsonb
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public', 'pg_temp'
AS $function$
  select jsonb_build_object(
    'chat', jsonb_build_object('id', c.id, 'kind', c.kind, 'name', c.name, 'avatar_url', c.avatar_url),
    'sender', public.push_actor(m.sender_id),
    'people', coalesce((
      -- Apply chat eligibility first, then resolve each recipient's devices once.
      with recipients as materialized (
        select cm.profile_id as id, x.mentioned, public.push_phones(cm.profile_id) as devices
        from public.chat_members cm
        cross join lateral (select c.kind = 'group' and exists (select from public.mentions mt
                                     where mt.message_id = m.id and mt.mentioned = cm.profile_id) as mentioned) x
       where cm.chat_id = c.id and cm.profile_id <> m.sender_id and cm.request_state = 'open'
         and (x.mentioned or cm.muted_until is null or cm.muted_until <= now())
         and not exists (select from public.ignored_chats ic where ic.chat_id = c.id and ic.profile_id = cm.profile_id)
         and not exists (select from public.blocks b
                          where (b.blocker = cm.profile_id and b.blocked = m.sender_id)
                             or (b.blocker = m.sender_id and b.blocked = cm.profile_id))
      )
      select jsonb_agg(jsonb_build_object('id', r.id, 'mentioned', r.mentioned) || r.devices)
        from recipients r
       where r.devices is not null and jsonb_array_length(r.devices -> 'phones') > 0), '[]'::jsonb))
    from public.messages m join public.chats c on c.id = m.chat_id
   where m.id = p_message and m.deleted_at is null
$function$;
revoke all on function public.push_message_facts(bigint) from public, anon, authenticated;
grant execute on function public.push_message_facts(bigint) to service_role;
commit;
