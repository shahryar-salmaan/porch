-- A room timer applies to future plain-text messages. Existing expiry dates are fixed.
begin;

alter table public.chats add column if not exists disappearing_seconds integer not null default 0
  check (disappearing_seconds in (0, 3600, 86400, 604800, 7776000));
alter table public.messages add column if not exists expires_at timestamptz;
create index if not exists messages_pending_expiry
  on public.messages(expires_at, id) where expires_at is not null and deleted_at is null;

create or replace function public.set_chat_disappearing(p_chat uuid, p_seconds integer)
returns void language plpgsql security definer set search_path = public as $$
declare
  viewer uuid := public.me();
begin
  if p_seconds is null or p_seconds not in (0, 3600, 86400, 604800, 7776000)
    or public.is_banned() or not public.in_chat(p_chat) or not public.can_send(p_chat, viewer) then
    raise exception 'not_allowed';
  end if;
  if exists (select from public.chats where id = p_chat and kind = 'group')
    and not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if exists (select from public.chat_members where chat_id = p_chat and request_state <> 'open') then
    raise exception 'request_pending';
  end if;
  update public.chats set disappearing_seconds = p_seconds
  where id = p_chat and disappearing_seconds is distinct from p_seconds;
  if not found then return; end if;
  perform public.chat_event(p_chat, viewer, public.pname(viewer) || case p_seconds
    when 0 then ' turned off disappearing messages'
    when 3600 then ' set new text messages to disappear after 1 hour'
    when 86400 then ' set new text messages to disappear after 24 hours'
    when 604800 then ' set new text messages to disappear after 7 days'
    when 7776000 then ' set new text messages to disappear after 90 days'
    end);
end;
$$;
revoke execute on function public.set_chat_disappearing(uuid, integer) from public, anon;
grant execute on function public.set_chat_disappearing(uuid, integer) to authenticated;

create or replace function public.messages_set_expiry()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  duration integer;
begin
  -- Never accept a client-supplied deadline, including when the timer is off.
  new.expires_at := null;
  if new.kind = 'system' then return new; end if;
  -- The existing after-insert trigger updates the room too. Lock in the same mode
  -- here so a timer change and text send have a single database ordering.
  select disappearing_seconds into duration from public.chats where id = new.chat_id for no key update;
  if duration > 0 then
    if new.image_url is not null or new.audio_url is not null or new.story_id is not null
      or new.story_ref is not null or cardinality(new.additional_image_urls) > 0 then
      raise exception 'disappearing_text_only';
    end if;
    new.expires_at := new.created_at + make_interval(secs => duration);
  end if;
  return new;
end;
$$;
revoke execute on function public.messages_set_expiry() from public, anon;
grant execute on function public.messages_set_expiry() to authenticated;
drop trigger if exists messages_set_expiry on public.messages;
-- Runs after messages_before_write assigns the server creation time.
create trigger messages_set_expiry before insert on public.messages
for each row execute function public.messages_set_expiry();

drop policy if exists "only live chat messages" on public.messages;
create policy "only live chat messages" on public.messages as restrictive for select to authenticated
using (expires_at is null or expires_at > statement_timestamp());

-- Reactions and new reports resolve the parent with this helper.
create or replace function public.message_chat(m bigint)
returns uuid language sql stable security definer set search_path = public as $$
  select chat_id from public.messages
  where id = m and (expires_at is null or expires_at > statement_timestamp());
$$;
revoke execute on function public.message_chat(bigint) from public, anon;
grant execute on function public.message_chat(bigint) to authenticated;

-- An outbox retry can acknowledge a previously accepted message whose content has already expired.
create or replace function public.chat_send_expired(p_chat uuid, p_client uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select public.in_chat(p_chat) and exists (
    select from public.messages where chat_id = p_chat and sender_id = public.me()
      and client_id = p_client and expires_at <= statement_timestamp()
  );
$$;
revoke execute on function public.chat_send_expired(uuid, uuid) from public, anon;
grant execute on function public.chat_send_expired(uuid, uuid) to authenticated;

-- Marking a message deleted uses the established triggers to clear its content.
-- Keep its row and existing report snapshots so replies and reports stay consistent.
create or replace function public.expire_chat_messages()
returns integer language plpgsql set search_path = public as $$
declare
  cleared integer;
begin
  with due as (
    select id from public.messages where expires_at <= statement_timestamp() and deleted_at is null
    order by expires_at, id limit 1000 for update skip locked
  )
  update public.messages m set deleted_at = statement_timestamp()
  from due where m.id = due.id;
  get diagnostics cleared = row_count;
  return cleared;
end;
$$;
revoke execute on function public.expire_chat_messages() from public, anon, authenticated;
grant execute on function public.expire_chat_messages() to service_role;

-- Enable pg_cron in production before running this file. The local SQL suite
-- exercises the same cleanup function directly without needing the extension.
do $$
begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-expire-chat-messages', '* * * * *', 'select public.expire_chat_messages()');
  end if;
end;
$$;

-- Recently sent disappearing text is never copied into inbox previews.
create or replace function public.chat_inbox(p_ignored boolean)
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint,
  muted_until timestamptz, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint, request_state text, last_seen boolean, last_gif boolean
)
language sql stable security definer set search_path = public as $$
  select ch.id, ch.kind, ch.name, ch.avatar_url, ch.last_message_at,
         op.id, op.username, op.display_name, op.avatar_url, op.is_bot, op.verified,
         case when lm.expires_at is null then lm.body end, lm.sender_id, lm.image_url is not null,
         (select count(*) from public.messages x
           where x.chat_id = ch.id and x.id > mine.last_read_id and x.deleted_at is null
             and x.sender_id is distinct from mine.profile_id
             and (x.expires_at is null or x.expires_at > statement_timestamp())),
         (select count(*) from public.chat_members y where y.chat_id = ch.id),
         mine.muted_until, op.nickname, mine.cleared_id, case when lm.expires_at is null then lm.kind else 'temporary' end, lm.audio_url is not null, mine.last_read_id,
         mine.request_state, coalesce(lm.sender_id=mine.profile_id and op.last_read_id>=lm.id and op.request_state='open',false),
         coalesce(lm.image_url ~* '[.]gif$', false)
  from public.chat_members mine
  join public.chats ch on ch.id = mine.chat_id
  left join lateral (
    select p.*, o.nickname, o.last_read_id, o.request_state from public.chat_members o join public.profiles p on p.id = o.profile_id
    where ch.kind = 'direct' and o.chat_id = ch.id and o.profile_id <> mine.profile_id limit 1
  ) op on true
  left join lateral (
    select m.id, m.body, m.sender_id, m.image_url, m.audio_url, m.kind, m.expires_at from public.messages m
    where m.chat_id = ch.id and m.deleted_at is null and m.id > mine.cleared_id
      and (m.expires_at is null or m.expires_at > statement_timestamp()) order by m.id desc limit 1
  ) lm on true
  where mine.profile_id = public.me() and (p_ignored or not mine.hidden)
    and p_ignored = exists (
      select from public.ignored_chats i where i.chat_id = ch.id and i.profile_id = mine.profile_id
    )
  order by (mine.request_state='pending'),ch.last_message_at desc;
$$;

-- These existing functions read as the database owner, so apply the deadline explicitly.
create or replace function public.owner_investigate_messages(p_chat uuid, p_reason text, p_before bigint default null, p_limit int default 100)
returns table (id bigint, sender_username text, sender_name text, body text, image_url text, audio_url text,
               created_at timestamptz, edited_at timestamptz, deleted_at timestamptz)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_reason, ''))) < 10 then raise exception 'reason_required'; end if;
  -- Use signed authentication claims. Refreshing a token does not refresh the MFA time.
  if (auth.jwt()->>'aal') is distinct from 'aal2' or not exists (
    select from jsonb_array_elements(auth.jwt()->'amr') factor
    where factor->>'method' in ('totp','mfa/totp')
      and to_timestamp((factor->>'timestamp')::double precision)
          between now()-interval '10 minutes' and now()+interval '30 seconds'
  ) then raise exception 'recent_verification_required'; end if;
  perform public.audit('chat.investigate_read', null,
    jsonb_build_object('chat', p_chat, 'reason', left(trim(p_reason), 500), 'before', p_before));
  return query
    select x.id, p.username, p.display_name, x.body, x.image_url, x.audio_url, x.created_at, x.edited_at, x.deleted_at
      from public.messages x left join public.profiles p on p.id = x.sender_id
     where x.chat_id = p_chat and (p_before is null or x.id < p_before)
       and (x.expires_at is null or x.expires_at > statement_timestamp())
     order by x.id desc
     limit least(greatest(coalesce(p_limit, 100), 1), 200);
end;
$$;

create or replace function public.bot_get_updates(p_key text, p_after bigint default 0, p_limit int default 50)
returns json language plpgsql stable security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
  v_name text := (select username from public.profiles where id = v_bot);
begin
  return coalesce((
    select json_agg(row_to_json(u) order by u.id) from (
      select m.id, m.chat_id, ch.kind as chat_kind, ch.name as chat_name,
             m.sender_id, p.username as sender_username, p.display_name as sender_name,
             m.body, m.reply_to, m.created_at,
             (ch.kind = 'direct' or m.body ilike '%@' || v_name || '%') as for_bot
        from public.messages m
        join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = v_bot
        join public.chats ch on ch.id = m.chat_id
        left join public.profiles p on p.id = m.sender_id
       where m.id > coalesce(p_after, 0)
         and m.sender_id is distinct from v_bot
         and m.deleted_at is null
         and (m.expires_at is null or m.expires_at > statement_timestamp())
         and m.created_at >= cm.joined_at
       order by m.id
       limit least(greatest(coalesce(p_limit, 50), 1), 100)
    ) u), '[]'::json);
end;
$$;

commit;
