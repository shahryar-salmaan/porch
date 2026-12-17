-- 005: more chat features.
--  * Mute a chat (no phone notifications until a time you pick, or forever).
--  * Delete a conversation for yourself (clears what you see; the other person keeps theirs).
--  * Nicknames in a chat, like Messenger.
--  * Voice messages (a new "voice" storage bucket, same folder rules as photos).
--  * Small grey "event" lines in groups: "Ann added Bob", "Ann made Bob an admin", and so on.
--    Everyone in the group gets these, so they also arrive as notifications.
-- Mark as read / unread needs no change: it uses last_read_id, which you could already set.
-- Safe to run more than once.

-- ------------------------------------------------------------ columns

alter table public.chat_members add column if not exists muted_until timestamptz;   -- 'infinity' = muted until turned back on
alter table public.chat_members add column if not exists nickname text;
alter table public.chat_members add column if not exists cleared_id bigint not null default 0;  -- hide messages up to here, for you only
alter table public.chat_members drop constraint if exists chat_members_nickname_len;
alter table public.chat_members add constraint chat_members_nickname_len check (char_length(nickname) between 1 and 40);

alter table public.messages add column if not exists kind text not null default 'text';
alter table public.messages add column if not exists audio_url text;
alter table public.messages add column if not exists audio_ms integer;
alter table public.messages drop constraint if exists messages_kind_check;
alter table public.messages add constraint messages_kind_check check (kind in ('text', 'system'));
alter table public.messages drop constraint if exists messages_audio_url_check;
alter table public.messages add constraint messages_audio_url_check
  check (audio_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/voice/');
alter table public.messages drop constraint if exists messages_audio_ms_check;
alter table public.messages add constraint messages_audio_ms_check check (audio_ms between 0 and 600000);
-- A message needs text, a photo or a voice clip (unless it was deleted).
alter table public.messages drop constraint if exists messages_check;
alter table public.messages drop constraint if exists messages_has_content;
alter table public.messages add constraint messages_has_content
  check (deleted_at is not null or char_length(trim(body)) > 0 or image_url is not null or audio_url is not null);

-- You may change these on your own membership row (the "mark as seen" policy already limits it to your own).
grant update (last_read_id, muted_until, cleared_id) on public.chat_members to authenticated;

-- ------------------------------------------------------------ guards

-- Only the database itself writes event lines; nobody can fake one.
-- A deleted message also loses its voice clip.
create or replace function public.messages_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    if new.kind = 'system' and coalesce(current_setting('porch.system_message', true), '') <> 'on' then
      raise exception 'not_allowed';
    end if;
  else
    new.kind := old.kind;
    if old.kind = 'system' then return old; end if;   -- event lines can't be edited or deleted
    if new.deleted_at is not null then new.audio_url := null; new.audio_ms := null;
    else new.audio_url := old.audio_url; new.audio_ms := old.audio_ms; end if;
  end if;
  return new;
end;
$$;
drop trigger if exists messages_guard on public.messages;
create trigger messages_guard before insert or update on public.messages
  for each row execute function public.messages_guard();

-- Writes a grey event line into a group. Only the functions below use it.
create or replace function public.chat_event(p_chat uuid, p_actor uuid, p_body text)
returns void language plpgsql security definer set search_path = public as $$
begin
  perform set_config('porch.system_message', 'on', true);
  insert into public.messages (chat_id, sender_id, kind, body) values (p_chat, p_actor, 'system', left(p_body, 300));
  perform set_config('porch.system_message', 'off', true);
end;
$$;
revoke execute on function public.chat_event(uuid, uuid, text) from public, anon, authenticated;

create or replace function public.pname(p uuid)
returns text language sql stable security definer set search_path = public as $$
  select coalesce((select display_name from public.profiles where id = p), 'Someone');
$$;
revoke execute on function public.pname(uuid) from public, anon, authenticated;

-- ------------------------------------------------------------ groups, now with event lines

create or replace function public.create_group(p_name text, p_members uuid[])
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_id uuid;
  v_p  uuid;
begin
  if public.is_banned() then raise exception 'banned'; end if;
  if char_length(trim(coalesce(p_name, ''))) = 0 then raise exception 'name_required'; end if;
  if coalesce(array_length(p_members, 1), 0) > 99 then raise exception 'too_many'; end if;
  insert into public.chats (kind, name, created_by) values ('group', left(trim(p_name), 60), v_me) returning id into v_id;
  insert into public.chat_members (chat_id, profile_id, role) values (v_id, v_me, 'admin');
  foreach v_p in array coalesce(p_members, '{}') loop
    if public.can_reach(v_me, v_p) then
      insert into public.chat_members (chat_id, profile_id) values (v_id, v_p) on conflict do nothing;
    end if;
  end loop;
  perform public.chat_event(v_id, v_me, public.pname(v_me) || ' created the group');
  return v_id;
end;
$$;

create or replace function public.add_group_member(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_new int;
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if (select count(*) from public.chat_members where chat_id = p_chat) >= 100 then raise exception 'too_many'; end if;
  if not public.can_reach(public.me(), p_profile) then raise exception 'not_allowed'; end if;
  insert into public.chat_members (chat_id, profile_id) values (p_chat, p_profile) on conflict do nothing;
  get diagnostics v_new = row_count;
  if v_new > 0 then
    perform public.chat_event(p_chat, public.me(), public.pname(public.me()) || ' added ' || public.pname(p_profile));
  end if;
end;
$$;

create or replace function public.remove_group_member(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_gone int;
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_profile = public.me() then raise exception 'use leave instead'; end if;
  delete from public.chat_members where chat_id = p_chat and profile_id = p_profile;
  get diagnostics v_gone = row_count;
  if v_gone > 0 then
    perform public.chat_event(p_chat, public.me(), public.pname(public.me()) || ' removed ' || public.pname(p_profile));
  end if;
end;
$$;

create or replace function public.set_group_admin(p_chat uuid, p_profile uuid, p_admin boolean)
returns void language plpgsql security definer set search_path = public as $$
declare v_changed int;
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_profile = public.me() and not p_admin then raise exception 'a group always keeps an admin'; end if;
  update public.chat_members set role = case when p_admin then 'admin' else 'member' end
   where chat_id = p_chat and profile_id = p_profile and role <> case when p_admin then 'admin' else 'member' end;
  get diagnostics v_changed = row_count;
  if v_changed > 0 then
    perform public.chat_event(p_chat, public.me(), public.pname(public.me())
      || case when p_admin then ' made ' || public.pname(p_profile) || ' an admin'
              else ' removed ' || public.pname(p_profile) || ' as an admin' end);
  end if;
end;
$$;

create or replace function public.rename_group(p_chat uuid, p_name text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if char_length(trim(coalesce(p_name, ''))) = 0 then raise exception 'name_required'; end if;
  update public.chats set name = left(trim(p_name), 60) where id = p_chat and kind = 'group';
  perform public.chat_event(p_chat, public.me(), public.pname(public.me()) || ' named the group ' || left(trim(p_name), 60));
end;
$$;

create or replace function public.leave_chat(p_chat uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if not exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = v_me) then
    return;
  end if;
  if (select kind from public.chats where id = p_chat) = 'direct' then
    update public.chat_members set hidden = true where chat_id = p_chat and profile_id = v_me;
    return;
  end if;
  delete from public.chat_members where chat_id = p_chat and profile_id = v_me;
  if not exists (select 1 from public.chat_members where chat_id = p_chat) then
    delete from public.chats where id = p_chat;
    return;
  elsif not exists (select 1 from public.chat_members where chat_id = p_chat and role = 'admin') then
    update public.chat_members set role = 'admin'
     where chat_id = p_chat
       and profile_id = (select profile_id from public.chat_members where chat_id = p_chat order by joined_at limit 1);
  end if;
  perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' left the group');
end;
$$;

-- ------------------------------------------------------------ nicknames, delete conversation

-- Anyone in a chat can set or clear (null) a nickname for anyone in it, as in Messenger.
create or replace function public.set_chat_nickname(p_chat uuid, p_profile uuid, p_nickname text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_nick text := nullif(left(trim(coalesce(p_nickname, '')), 40), '');
begin
  if public.is_banned() or not public.in_chat(p_chat) then raise exception 'not_allowed'; end if;
  update public.chat_members set nickname = v_nick
   where chat_id = p_chat and profile_id = p_profile and nickname is distinct from v_nick;
  if not found then return; end if;
  perform public.chat_event(p_chat, v_me,
    case when v_nick is null then public.pname(v_me) || ' cleared the nickname for ' || public.pname(p_profile)
         else public.pname(v_me) || ' set the nickname for ' || public.pname(p_profile) || ' to ' || v_nick end);
end;
$$;

-- Delete a conversation for yourself: its messages disappear from your view and it
-- leaves your list until someone writes again. Nobody else loses anything.
create or replace function public.clear_chat(p_chat uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_last bigint;
begin
  if not public.in_chat(p_chat) then return; end if;
  select coalesce(max(id), 0) into v_last from public.messages where chat_id = p_chat;
  update public.chat_members set cleared_id = v_last, last_read_id = greatest(last_read_id, v_last), hidden = true
   where chat_id = p_chat and profile_id = public.me();
end;
$$;

-- A new message brings a deleted/hidden chat back for everyone.
create or replace function public.messages_after_insert()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_kind text;
  v_user uuid;
begin
  update public.chats set last_message_at = new.created_at where id = new.chat_id returning kind into v_kind;
  update public.chat_members set last_read_id = new.id where chat_id = new.chat_id and profile_id = new.sender_id;
  update public.chat_members set hidden = false where chat_id = new.chat_id and hidden;
  if v_kind = 'group' and new.kind = 'text' and new.sender_id is not null and new.body ~ '@[A-Za-z0-9]' then
    for v_user in
      select m.profile_id from public.chat_members m
      join public.profiles p on p.id = m.profile_id
      where m.chat_id = new.chat_id
        and m.profile_id <> new.sender_id
        and p.username in (select public.mentioned_usernames(new.body))
    loop
      insert into public.mentions (mentioned, author, message_id) values (v_user, new.sender_id, new.id) on conflict do nothing;
      perform public.notify(v_user, new.sender_id, 'mention', null, new.chat_id);
    end loop;
  end if;
  return null;
end;
$$;

-- Your chat list, now also with mute, the other person's nickname, your cleared point,
-- and the newest message after it.
drop function if exists public.my_chats();
create function public.my_chats()
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint,
  muted_until timestamptz, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint
)
language sql stable security definer set search_path = public as $$
  select ch.id, ch.kind, ch.name, ch.avatar_url, ch.last_message_at,
         op.id, op.username, op.display_name, op.avatar_url, op.is_bot, op.verified,
         lm.body, lm.sender_id, lm.image_url is not null,
         (select count(*) from public.messages x
           where x.chat_id = ch.id and x.id > mine.last_read_id and x.sender_id is distinct from mine.profile_id),
         (select count(*) from public.chat_members y where y.chat_id = ch.id),
         mine.muted_until, op.nickname, mine.cleared_id, lm.kind, lm.audio_url is not null, mine.last_read_id
  from public.chat_members mine
  join public.chats ch on ch.id = mine.chat_id
  left join lateral (
    select p.*, o.nickname from public.chat_members o join public.profiles p on p.id = o.profile_id
    where ch.kind = 'direct' and o.chat_id = ch.id and o.profile_id <> mine.profile_id limit 1
  ) op on true
  left join lateral (
    select m.body, m.sender_id, m.image_url, m.audio_url, m.kind from public.messages m
    where m.chat_id = ch.id and m.deleted_at is null and m.id > mine.cleared_id order by m.id desc limit 1
  ) lm on true
  where mine.profile_id = public.me() and not mine.hidden
  order by ch.last_message_at desc;
$$;

revoke execute on function public.create_group(text, uuid[]), public.add_group_member(uuid, uuid),
  public.remove_group_member(uuid, uuid), public.set_group_admin(uuid, uuid, boolean), public.rename_group(uuid, text),
  public.leave_chat(uuid), public.set_chat_nickname(uuid, uuid, text), public.clear_chat(uuid), public.my_chats()
  from public, anon;
grant execute on function public.create_group(text, uuid[]), public.add_group_member(uuid, uuid),
  public.remove_group_member(uuid, uuid), public.set_group_admin(uuid, uuid, boolean), public.rename_group(uuid, text),
  public.leave_chat(uuid), public.set_chat_nickname(uuid, uuid, text), public.clear_chat(uuid), public.my_chats()
  to authenticated;

-- ------------------------------------------------------------ voice clips

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('voice', 'voice', true, 10485760,
        array['audio/webm', 'audio/ogg', 'audio/mp4', 'audio/mpeg', 'audio/aac', 'audio/x-m4a', 'audio/3gpp'])
on conflict (id) do update set file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "upload own voice" on storage.objects;
create policy "upload own voice" on storage.objects for insert to authenticated
  with check (bucket_id = 'voice' and public.owns_folder(name) and not public.is_banned());
drop policy if exists "delete own voice" on storage.objects;
create policy "delete own voice" on storage.objects for delete to authenticated
  using (bucket_id = 'voice' and public.owns_folder(name));

-- The phone notification function reads the new columns too.
grant select on public.chat_members, public.messages to service_role;
