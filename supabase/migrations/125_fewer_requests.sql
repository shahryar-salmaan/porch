-- Fewer requests per person (safe to run more than once).
--
--  * im_here: an open app says "I'm here" and gets who else is around in one request, instead of two.
--    It runs with the caller's own rights: the privacy rules of public.presence decide who is in the answer,
--    and you can only speak for a profile you own. Times are compared on the server, so a phone whose
--    clock is wrong no longer sees everyone as offline ("ago" = seconds since they were last here).
--  * push_message_facts / push_person_facts: what the notification sender (supabase/functions/push) needs to
--    know, in one request instead of about nine for each message. Only the server itself may call them:
--    they return phone addresses.

create or replace function public.im_here(p_profile uuid default null, p_state text default 'online', p_activity text default '')
returns table (user_id uuid, state text, activity text, ago int)
language plpgsql volatile security invoker set search_path = public, pg_temp as $$
#variable_conflict use_column
begin
  if p_profile is not null then
    insert into public.presence (user_id, state, activity, source)
    values (p_profile, p_state, left(coalesce(p_activity, ''), 60), 'manual')
    on conflict (user_id) do update set state = excluded.state, activity = excluded.activity, source = excluded.source;
  end if;
  return query
    select pr.user_id, pr.state::text, pr.activity::text, greatest(0, extract(epoch from now() - pr.updated_at))::int
      from public.presence pr
     where pr.updated_at > now() - interval '75 seconds';
end;
$$;
revoke all on function public.im_here(uuid, text, text) from public, anon;
grant execute on function public.im_here(uuid, text, text) to authenticated;

-- The phones of the account behind a profile, and that profile's notification choices.
-- Null when nothing should be sent: no account (a page or bot), another profile is in use, or banned.
create or replace function public.push_phones(p_profile uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
           'prefs', (select to_jsonb(np) from public.notification_prefs np where np.profile_id = p_profile),
           'phones', coalesce((select jsonb_agg(d.token) from public.push_devices d where d.owner_id = po.owner_id), '[]'::jsonb))
    from public.profile_owners po
   where po.profile_id = p_profile
     and not exists (select from public.account_settings s
                      where s.owner_id = po.owner_id and s.active_profile is not null and s.active_profile <> p_profile)
     and not exists (select from public.banned_accounts b
                      where b.owner_id = po.owner_id and (b.until is null or b.until > now()))
   limit 1
$$;

create or replace function public.push_actor(p_profile uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url)
    from public.profiles p where p.id = p_profile
$$;

-- A new message: the chat, who wrote it, and everyone it should reach (not the writer, not people who
-- haven't accepted the chat, ignore it, muted it, or have a block with the writer; a mention gets past a mute).
create or replace function public.push_message_facts(p_message bigint)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
    'chat', jsonb_build_object('id', c.id, 'kind', c.kind, 'name', c.name, 'avatar_url', c.avatar_url),
    'sender', public.push_actor(m.sender_id),
    'people', coalesce((
      select jsonb_agg(jsonb_build_object('id', cm.profile_id, 'mentioned', x.mentioned) || ph.phones)
        from public.chat_members cm
        cross join lateral (select c.kind = 'group' and exists (select from public.mentions mt
                                     where mt.message_id = m.id and mt.mentioned = cm.profile_id) as mentioned) x
        cross join lateral (select public.push_phones(cm.profile_id) as phones) ph
       where cm.chat_id = c.id and cm.profile_id <> m.sender_id and cm.request_state = 'open'
         and (x.mentioned or cm.muted_until is null or cm.muted_until <= now())
         and not exists (select from public.ignored_chats ic where ic.chat_id = c.id and ic.profile_id = cm.profile_id)
         and not exists (select from public.blocks b
                          where (b.blocker = cm.profile_id and b.blocked = m.sender_id)
                             or (b.blocker = m.sender_id and b.blocked = cm.profile_id))
         and ph.phones is not null and jsonb_array_length(ph.phones -> 'phones') > 0), '[]'::jsonb))
    from public.messages m join public.chats c on c.id = m.chat_id
   where m.id = p_message and m.deleted_at is null
$$;

-- Any other notification: the person's phones and choices, and who did it. Null when nothing should be sent.
create or replace function public.push_person_facts(p_profile uuid, p_actor uuid default null, p_chat uuid default null)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select public.push_phones(p_profile) || jsonb_build_object('actor', public.push_actor(p_actor))
   where p_chat is null
      or not exists (select from public.ignored_chats ic where ic.chat_id = p_chat and ic.profile_id = p_profile)
$$;

revoke all on function public.push_phones(uuid), public.push_actor(uuid), public.push_message_facts(bigint),
  public.push_person_facts(uuid, uuid, uuid) from public, anon, authenticated;
grant execute on function public.push_message_facts(bigint), public.push_person_facts(uuid, uuid, uuid) to service_role;

notify pgrst, 'reload schema';
