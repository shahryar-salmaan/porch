-- 193: adding somebody to a group who isn't your friend asks them first: it comes to their message requests. And writing
-- to a page goes straight to its inbox: a page is there to be written to. Everyone in a group can add people; an admin
-- can switch on that an admin says yes first (chats.add_approval, off by default). Safe to re-run.
-- Somebody invited is NOT a member: they have no row in chat_members, so they read nothing, aren't counted, and can't
-- become an admin. The group sees "Invited", the same whether they said no or haven't looked: that is theirs to tell.
begin;

alter table public.chats add column if not exists add_approval boolean not null default false;

-- answer: 'asked' = a member wants to add them and an admin hasn't said yes yet (the person knows nothing of it);
-- 'pending' = invited; 'declined' = they said no
create table if not exists porch_private.group_invites (
  chat_id uuid not null references public.chats (id) on delete cascade,
  profile_id uuid not null references public.profiles (id) on delete cascade,
  invited_by uuid references public.profiles (id) on delete set null,
  answer text not null default 'pending' check (answer in ('asked', 'pending', 'declined')),
  taken_back boolean not null default false,
  created_at timestamptz not null default now(),
  primary key (chat_id, profile_id)
);
create index if not exists group_invites_person on porch_private.group_invites (profile_id);
create index if not exists group_invites_by on porch_private.group_invites (invited_by, created_at);
alter table porch_private.group_invites enable row level security;
revoke all on porch_private.group_invites from public, anon, authenticated;

do $$
declare d text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if position('groups.invites_per_day' in d) = 0 then
    if position('    (''bots.on''' in d) = 0 then raise exception 'migration 193: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', $r$    ('groups.invites_per_day',    'Groups',   'Group invitations a day',       'How many people who aren''t their friends someone can invite to groups in a day.', 50, 0, 1000),
    ('bots.on'$r$);
  end if;
end $$;

/** Puts somebody in the group (friends and bots) or invites them (everyone else): 'added', 'invited', or null when nothing changed. */
create or replace function porch_private.add_to_group(p_chat uuid, p_me uuid, p_who uuid)
returns text language plpgsql security definer set search_path = '' as $$
declare v_new int; v public.chat_members;
begin
  if exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = p_who) then return null; end if;
  if public.are_friends(p_me, p_who) or (select is_bot from public.profiles where id = p_who) then
    insert into public.chat_members (chat_id, profile_id) values (p_chat, p_who) on conflict do nothing;
    get diagnostics v_new = row_count;
    delete from porch_private.group_invites where chat_id = p_chat and profile_id = p_who;
    return case when v_new > 0 then 'added' end;
  end if;
  if public.is_restricted(p_me, 'messages') then raise exception 'restricted: no messages'; end if;
  perform pg_advisory_xact_lock(hashtextextended('group_invites:' || p_me, 0));
  if (select count(*) from porch_private.group_invites where invited_by = p_me and created_at > now() - interval '1 day') >= public.rule('groups.invites_per_day') then
    raise exception 'rate_limited' using hint = 'invitations';
  end if;
  -- somebody who said no isn't asked again: they can still change their mind by themselves
  insert into porch_private.group_invites as i (chat_id, profile_id, invited_by) values (p_chat, p_who, p_me)
  on conflict (chat_id, profile_id) do update set taken_back = false, invited_by = excluded.invited_by, created_at = now() where i.taken_back;
  get diagnostics v_new = row_count;
  return case when v_new > 0 then 'invited' end;
end $$;
revoke all on function porch_private.add_to_group(uuid, uuid, uuid) from public, anon, authenticated;

create or replace function public.add_group_member(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v text; v_me uuid := public.me(); v_admin boolean := public.is_group_admin(p_chat);
begin
  if public.is_banned() or not exists (select 1 from public.chats c join public.chat_members m on m.chat_id = c.id and m.profile_id = v_me where c.id = p_chat and c.kind = 'group') then
    raise exception 'not_allowed';
  end if;
  perform 1 from public.chats where id = p_chat for update;
  if (select count(*) from public.chat_members where chat_id = p_chat)
     + (select count(*) from porch_private.group_invites where chat_id = p_chat and not taken_back) >= 100 then raise exception 'too_many'; end if;
  if not public.can_reach(v_me, p_profile) then raise exception 'not_allowed'; end if;
  -- a bot can read what is written in a group: an admin decides about those
  if not v_admin and (select is_bot from public.profiles where id = p_profile) then raise exception 'bots_by_admins'; end if;
  if not v_admin and (select add_approval from public.chats where id = p_chat) then
    if public.is_restricted(v_me, 'messages') then raise exception 'restricted: no messages'; end if;
    if exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = p_profile)
       or exists (select 1 from porch_private.group_invites where chat_id = p_chat and profile_id = p_profile and not (taken_back and answer = 'pending')) then return; end if;
    perform pg_advisory_xact_lock(hashtextextended('group_invites:' || v_me, 0));
    if (select count(*) from porch_private.group_invites where invited_by = v_me and created_at > now() - interval '1 day') >= public.rule('groups.invites_per_day') then
      raise exception 'rate_limited' using hint = 'invitations';
    end if;
    insert into porch_private.group_invites as i (chat_id, profile_id, invited_by, answer) values (p_chat, p_profile, v_me, 'asked')
    on conflict (chat_id, profile_id) do update set answer = 'asked', taken_back = false, invited_by = excluded.invited_by, created_at = now();
    perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' asked to add ' || public.pname(p_profile));
    return;
  end if;
  -- an admin adds somebody another member had asked for: that is the yes
  delete from porch_private.group_invites where v_admin and chat_id = p_chat and profile_id = p_profile and answer = 'asked';
  v := porch_private.add_to_group(p_chat, v_me, p_profile);
  if v is not null then
    perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' ' || v || ' ' || public.pname(p_profile));
  end if;
end $$;

/** An admin answers what a member asked. Yes: as if that member had added them (their friend comes straight in, others are invited). */
create or replace function public.answer_group_add(p_chat uuid, p_profile uuid, p_yes boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_by uuid; v text; v_me uuid := public.me();
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_yes is null then raise exception 'not_allowed'; end if;
  perform 1 from public.chats where id = p_chat for update;
  delete from porch_private.group_invites where chat_id = p_chat and profile_id = p_profile and answer = 'asked' returning invited_by into v_by;
  if not found then return; end if;       -- another admin was first
  if not p_yes then return; end if;
  -- they asked by themselves, with the group's link (195): straight in
  if v_by = p_profile then
    if (select count(*) from public.chat_members where chat_id = p_chat) >= 100 then raise exception 'too_many'; end if;
    insert into public.chat_members (chat_id, profile_id) values (p_chat, p_profile) on conflict do nothing;
    if found then perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' added ' || public.pname(p_profile)); end if;
    return;
  end if;
  if v_by is null or not public.can_reach(v_by, p_profile) then raise exception 'not_allowed'; end if;
  v := porch_private.add_to_group(p_chat, v_by, p_profile);
  if v is not null then perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' ' || v || ' ' || public.pname(p_profile)); end if;
end $$;

/** Whether an admin has to say yes before somebody new comes in. Off: everyone in the group can add people. */
create or replace function public.set_group_approval(p_chat uuid, p_on boolean)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_on is null then raise exception 'not_allowed'; end if;
  update public.chats set add_approval = p_on where id = p_chat and kind = 'group' and add_approval <> p_on;
  if not found then return; end if;
  perform public.chat_event(p_chat, public.me(), public.pname(public.me()) || case when p_on then ' turned on approval for new people' else ' let everyone add people' end);
end $$;

create or replace function public.create_group(p_name text, p_members uuid[])
returns uuid language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_id uuid; v_p uuid;
begin
  if public.is_banned() then raise exception 'banned'; end if;
  if char_length(trim(coalesce(p_name, ''))) = 0 then raise exception 'name_required'; end if;
  if coalesce(array_length(p_members, 1), 0) > 99 then raise exception 'too_many'; end if;
  insert into public.chats (kind, name, created_by) values ('group', left(trim(p_name), 60), v_me) returning id into v_id;
  insert into public.chat_members (chat_id, profile_id, role, creator) values (v_id, v_me, 'admin', true);
  foreach v_p in array coalesce(p_members, '{}') loop
    if public.can_reach(v_me, v_p) then perform porch_private.add_to_group(v_id, v_me, v_p); end if;
  end loop;
  perform public.chat_event(v_id, v_me, public.pname(v_me) || ' created the group');
  return v_id;
end $$;

-- Accept and Decline are the same two buttons for a message request and an invitation, so older apps work too.
create or replace function public.answer_chat_request(p_chat uuid, p_accept boolean)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if public.is_banned() or p_accept is null then raise exception 'not_allowed'; end if;
  if exists (select 1 from porch_private.group_invites where chat_id = p_chat and profile_id = v_me and answer <> 'asked') then
    perform 1 from public.chats where id = p_chat for update;
    if not exists (select 1 from porch_private.group_invites where chat_id = p_chat and profile_id = v_me and answer <> 'asked' and not taken_back) then raise exception 'invite_gone'; end if;
    if not p_accept then
      update porch_private.group_invites set answer = 'declined' where chat_id = p_chat and profile_id = v_me;
      return;
    end if;
    if (select count(*) from public.chat_members where chat_id = p_chat) >= 100 then raise exception 'too_many'; end if;
    delete from porch_private.group_invites where chat_id = p_chat and profile_id = v_me;
    insert into public.chat_members (chat_id, profile_id) values (p_chat, v_me) on conflict do nothing;
    -- what was written before isn't "new" for them (the line itself counts as read by whoever it is from)
    perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' joined the group');
    return;
  end if;
  update public.chat_members set request_state = case when p_accept then 'open' else 'declined' end, hidden = not p_accept
   where chat_id = p_chat and profile_id = v_me and (request_state = 'pending' or (p_accept and request_state = 'declined'));
  if not found then raise exception 'not_allowed'; end if;
end $$;

create or replace function public.undo_decline_request(p_chat uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.is_banned() then raise exception 'not_allowed'; end if;
  update porch_private.group_invites set answer = 'pending' where chat_id = p_chat and profile_id = public.me() and answer = 'declined' and not taken_back;
  if found then return; end if;
  update public.chat_members set request_state = 'pending', hidden = false
   where chat_id = p_chat and profile_id = public.me() and request_state = 'declined';
  if not found then raise exception 'not_allowed'; end if;
end $$;

-- Groups have no username; other_id is the chat itself then (the apps need one to draw the picture).
create or replace function public.declined_requests()
returns table (id uuid, other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text, last_message_at timestamptz)
language sql stable security definer set search_path = public as $$
  select * from (
    select ch.id, p.id, p.username, p.display_name, p.avatar_url, p.is_bot, p.verified, ch.last_message_at as at
      from public.chat_members mine
      join public.chats ch on ch.id = mine.chat_id and ch.kind = 'direct'
      join public.chat_members o on o.chat_id = ch.id and o.profile_id <> mine.profile_id
      join public.profiles p on p.id = o.profile_id
     where mine.profile_id = public.me() and mine.request_state = 'declined'
       and not public.blocked_either(mine.profile_id, p.id)
    union all
    select ch.id, ch.id, '', coalesce(ch.name, ''), ch.avatar_url, false, null, i.created_at
      from porch_private.group_invites i join public.chats ch on ch.id = i.chat_id
     where i.profile_id = public.me() and i.answer = 'declined' and not i.taken_back
       and (i.invited_by is null or not public.blocked_either(i.profile_id, i.invited_by))
  ) x order by at desc nulls last limit 100;
$$;

-- The chats list: invitations stand among the requests.
do $$
declare d text; n text;
begin
  d := replace(pg_get_functiondef('public.chat_inbox(boolean)'::regprocedure), chr(13), '');
  if position('group_invites' in d) = 0 then
    n := regexp_replace(d, 'AS \$function\$\s*select ch\.id,', 'AS $function$
  select * from (
  select ch.id,');
    n := regexp_replace(n, 'order by \(mine\.request_state=''pending''\),\s*ch\.last_message_at desc;', $r$union all
  -- invitations to groups (193): not a member yet, so nothing that was written there
  select ch.id, ch.kind, ch.name, ch.avatar_url, i.created_at, null::uuid, null::text, null::text, null::text, null::boolean, null::text,
         coalesce(public.pname(i.invited_by) || ' invited you to this group', 'You are invited to this group'), i.invited_by, false, 0::bigint,
         (select count(*) from public.chat_members y where y.chat_id = ch.id),
         null::timestamptz, null::text, 0::bigint, 'system'::text, false, 0::bigint, 'pending'::text, false, false, false, null::text
    from porch_private.group_invites i join public.chats ch on ch.id = i.chat_id
   where not p_ignored and i.profile_id = public.me() and i.answer = 'pending' and not i.taken_back
     and (i.invited_by is null or not public.blocked_either(i.profile_id, i.invited_by))
  ) list(id, kind, name, avatar_url, last_message_at, other_id, other_username, other_name, other_avatar, other_is_bot, other_verified, last_body,
         last_sender, last_has_image, unread, member_count, muted_until, other_nickname, cleared_id, last_kind, last_has_audio, last_read_id,
         request_state, last_seen, last_gif, last_sticker, last_sender_name)
  order by (list.request_state = 'pending'), list.last_message_at desc;$r$);
    if n = d or position('select * from (' in n) = 0 or position('union all' in n) = 0 then raise exception 'migration 193: chat_inbox looks different'; end if;
    execute n;
  end if;
end $$;

/** What you see before you answer: who asks, and who is in the group. Only for the person invited. */
create or replace function public.group_invite(p_chat uuid)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', c.id, 'name', c.name, 'avatar_url', c.avatar_url, 'answer', i.answer,
    'by', (select jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url, 'verified', p.verified) from public.profiles p where p.id = i.invited_by),
    'count', (select count(*) from public.chat_members m where m.chat_id = c.id),
    'members', coalesce((select jsonb_agg(x.o order by x.mine desc, x.at) from (
        select jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url, 'verified', p.verified,
                 'friend', public.are_friends(i.profile_id, p.id)) o, public.are_friends(i.profile_id, p.id) mine, m.joined_at at
          from public.chat_members m join public.profiles p on p.id = m.profile_id
         where m.chat_id = c.id and not public.blocked_either(i.profile_id, p.id)
         order by 2 desc, 3 limit 12) x), '[]'::jsonb))
    from porch_private.group_invites i join public.chats c on c.id = i.chat_id
   where i.chat_id = p_chat and i.profile_id = public.me() and i.answer <> 'asked' and not i.taken_back
$$;

drop function if exists public.group_invited(uuid);
/** Who was invited and isn't in the group yet, for its members. Never whether somebody said no. by_name '' = asked with the group's link (195). */
create or replace function public.group_invited(p_chat uuid)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_bot boolean, asked boolean, by_name text)
language sql stable security definer set search_path = '' as $$
  select p.id, p.username, p.display_name, p.avatar_url, p.verified, p.is_bot, i.answer = 'asked', case when i.invited_by = i.profile_id then '' else public.pname(i.invited_by) end
    from porch_private.group_invites i join public.profiles p on p.id = i.profile_id
   where i.chat_id = p_chat and not i.taken_back and public.in_chat(p_chat)
   order by i.answer = 'asked' desc, i.created_at desc
$$;

/** An admin takes an invitation back. Whether they had said no stays known here, so they aren't asked again and again. */
create or replace function public.take_back_invite(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  update porch_private.group_invites set taken_back = true where chat_id = p_chat and profile_id = p_profile and answer <> 'asked';
end $$;

revoke all on function public.add_group_member(uuid, uuid), public.create_group(text, uuid[]), public.answer_chat_request(uuid, boolean),
  public.undo_decline_request(uuid), public.declined_requests(), public.group_invite(uuid), public.group_invited(uuid), public.take_back_invite(uuid, uuid),
  public.answer_group_add(uuid, uuid, boolean), public.set_group_approval(uuid, boolean) from public, anon;
grant execute on function public.add_group_member(uuid, uuid), public.create_group(text, uuid[]), public.answer_chat_request(uuid, boolean),
  public.undo_decline_request(uuid), public.declined_requests(), public.group_invite(uuid), public.group_invited(uuid), public.take_back_invite(uuid, uuid),
  public.answer_group_add(uuid, uuid, boolean), public.set_group_approval(uuid, boolean) to authenticated;

-- Writing to a page: straight to its inbox.
do $$
declare d text; n text;
begin
  d := replace(pg_get_functiondef('public.start_direct_chat(uuid)'::regprocedure), chr(13), '');
  if position('is_page' in d) = 0 then
    n := regexp_replace(d, 'where id in \(p_other,\s*v_me\) and is_bot', 'where id in (p_other,v_me) and is_bot or id = p_other and is_page');
    if n = d then raise exception 'migration 193: start_direct_chat looks different'; end if;
    execute n;
  end if;
  -- but a stranger can't ring a page that never wrote to them
  d := replace(pg_get_functiondef('public.start_call(uuid)'::regprocedure), chr(13), '');
  if position('is_page' in d) = 0 then
    n := replace(d, 'if v_other is null or not public.can_send(p_chat, v_me) then raise exception ''call_cant''; end if;',
      'if v_other is null or not public.can_send(p_chat, v_me) then raise exception ''call_cant''; end if;
  if (select is_page from public.profiles where id = v_other) and not public.are_friends(v_me, v_other)
     and not exists (select 1 from public.messages where chat_id = p_chat and sender_id = v_other) then raise exception ''call_cant''; end if;');
    if n = d then raise exception 'migration 193: start_call looks different'; end if;
    execute n;
  end if;
end $$;

-- the ones waiting at pages now
update public.chat_members m set request_state = 'open', hidden = false
  from public.chats c, public.profiles p
 where m.request_state = 'pending' and c.id = m.chat_id and c.kind = 'direct' and p.id = m.profile_id and p.is_page;

notify pgrst, 'reload schema';
commit;
