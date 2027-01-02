-- 208: a bot can listen to its maker's own voice messages, when the maker lets it (the owner's wish, 2 Jan 2027, for Lily:
-- "is there any way she can listen to voice messages?").
-- One more switch beside Notes, Tasks, Calendar and Wallet (206), off at first. Only what the maker spoke themselves, only in the
-- chat where just the two of them are, only the profile that switched it on. Never anybody else's voice, never a forwarded
-- message, never in a group: other people didn't say yes. For every other voice message update 192 still holds.
-- Safe to run more than once.
begin;

alter table porch_private.bot_apps drop constraint if exists bot_apps_app_check;
alter table porch_private.bot_apps add constraint bot_apps_app_check check (app in ('notes', 'tasks', 'calendar', 'wallet', 'voice'));

create or replace function public.set_bot_app(p_bot uuid, p_app text, p_on boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() or not public.owns(v_me)
     or not exists (select 1 from public.bots where profile_id = p_bot and owner_id = auth.uid()) then raise exception 'not_allowed'; end if;
  if p_app is null or p_app not in ('notes', 'tasks', 'calendar', 'wallet', 'voice') then raise exception 'unknown app'; end if;
  if coalesce(p_on, false) then
    insert into porch_private.bot_apps (bot, app, profile) values (p_bot, p_app, v_me) on conflict (bot, app) do update set profile = excluded.profile, given_at = now();
  else delete from porch_private.bot_apps where bot = p_bot and app = p_app; end if;
end $$;
revoke execute on function public.set_bot_app(uuid, text, boolean) from public, anon;
grant execute on function public.set_bot_app(uuid, text, boolean) to authenticated;

/** Whose app the bot behind this key may use; it must still be its maker's own profile. 'voice' is no app to read or write. */
create or replace function porch_private.bot_app_of(p_bot uuid, p_app text)
returns uuid language plpgsql stable security definer set search_path = '' as $$
declare v uuid;
begin
  select a.profile into v from porch_private.bot_apps a join public.bots b on b.profile_id = a.bot
    join public.profile_owners o on o.profile_id = a.profile and o.owner_id = b.owner_id where a.bot = p_bot and a.app = p_app and a.app <> 'voice';
  if v is null then raise exception 'not switched on: your maker can let you use % in Porch, Settings, Developer', coalesce(p_app, 'this'); end if;
  return v;
end $$;
revoke execute on function porch_private.bot_app_of(uuid, text) from public, anon, authenticated;

/** A voice message this bot may listen to: its file, or null. */
create or replace function porch_private.bot_voice_of(p_bot uuid, p_message bigint)
returns text language sql stable security definer set search_path = '' as $$
  select m.audio_url from public.messages m
    join public.chats c on c.id = m.chat_id and c.kind = 'direct'
    join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = p_bot
    join porch_private.bot_apps a on a.bot = p_bot and a.app = 'voice' and a.profile = m.sender_id
    join public.bots b on b.profile_id = p_bot
    join public.profile_owners o on o.profile_id = a.profile and o.owner_id = b.owner_id
   where m.id = p_message
     and m.audio_url is not null and not m.forwarded and m.deleted_at is null and m.created_at >= cm.joined_at and (m.expires_at is null or m.expires_at > now())
     -- the file is the one they spoke: in their own folder, in this chat
     and m.audio_url like 'chat-media/' || m.sender_id || '/' || m.chat_id || '/%'
$$;
revoke execute on function porch_private.bot_voice_of(uuid, bigint) from public, anon, authenticated;

/** One voice message of the bot's maker: {voice, ms}. The file opens like a photo, through the file helper (bot/open). */
create or replace function public.bot_hear(p_key text, p_message bigint)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v text;
begin
  perform porch_private.bot_slow(v_bot, 'questions', 60);
  if not exists (select 1 from porch_private.bot_apps where bot = v_bot and app = 'voice') then
    raise exception 'not switched on: your maker can let you hear their voice messages in Porch, Settings, Developer'; end if;
  v := porch_private.bot_voice_of(v_bot, p_message);
  if p_message is null or v is null then raise exception 'you can hear only what your maker says to you alone'; end if;
  return (select jsonb_build_object('voice', v, 'ms', m.audio_ms) from public.messages m where m.id = p_message);
end $$;
revoke execute on function public.bot_hear(text, bigint) from public;
grant execute on function public.bot_hear(text, bigint) to anon, authenticated;

/** May this bot open this file from a chat: a photo from a chat it is in, or a voice message of its maker (above)? */
create or replace function public.bot_file_open(p_key text, p_name text)
returns boolean language plpgsql volatile security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'questions', 60);
  if p_name !~ '^[0-9a-f-]{36}/[0-9a-f-]{36}/[A-Za-z0-9_.-]{1,120}$' then return false; end if;
  return exists (select 1 from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = v_bot
    where m.chat_id = split_part(p_name, '/', 2)::uuid and m.deleted_at is null and m.created_at >= cm.joined_at
      and (m.expires_at is null or m.expires_at > now())
      and (m.image_url = 'chat-media/' || p_name or m.additional_image_urls @> array['chat-media/' || p_name]))
    or exists (select 1 from public.messages m where m.chat_id = split_part(p_name, '/', 2)::uuid and m.audio_url = 'chat-media/' || p_name
      and porch_private.bot_voice_of(v_bot, m.id) is not null);
end $$;
revoke execute on function public.bot_file_open(text, text) from public;
grant execute on function public.bot_file_open(text, text) to anon, authenticated;

notify pgrst, 'reload schema';
commit;
