-- 192: bots can send voice messages. Safe to run more than once.
--
-- The bot's program uploads the sound through the file helper (bot/voice, which asks bot_file_add) and then calls
-- bot_voice. A minute and 1 MB at most; it counts as a message and in the bot's megabytes a day, like a photo.
-- A bot still can't listen to people's voice messages: bot_file_open knows photos only. Keep it so.

/** May this bot save a photo or a voice message, for a chat or (photos, without one) for a post? Its new name, or why not, as "no: …". */
create or replace function public.bot_file_add(p_key text, p_chat uuid, p_bytes bigint, p_type text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_end text; v_name text; v_bucket text := case when p_chat is null then 'photos' else 'chat-media' end;
  v_voice boolean := p_type in ('audio/mp4', 'audio/mpeg', 'audio/wav');
begin
  v_end := case p_type when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
                       when 'audio/mp4' then 'm4a' when 'audio/mpeg' then 'mp3' when 'audio/wav' then 'wav' end;
  if v_end is null then return case when p_type like 'audio/%' then 'no: only m4a, mp3 and wav' else 'no: only jpg, png, webp and gif' end; end if;
  if v_voice and p_chat is null then return 'no: voice messages are only for chats'; end if;
  if v_voice and (p_bytes is null or p_bytes < 1 or p_bytes > 1048576) then return 'no: a voice message can be 1 MB at most'; end if;
  if p_bytes is null or p_bytes < 1 or p_bytes > 2 * 1048576 then return 'no: a photo can be 2 MB at most'; end if;
  if p_chat is not null and not public.can_send(p_chat, v_bot) then return 'no: bot is not in this chat'; end if;
  if p_chat is null and (select can_post from public.bots where profile_id = v_bot) <> 'yes' then return 'no: posting needs approval'; end if;
  perform porch_private.bot_slow(v_bot, 'photos', 20);
  perform pg_advisory_xact_lock(hashtextextended('file_add:' || v_bot, 0));
  if (select coalesce(sum(bytes), 0) + p_bytes from public.stored_files where profile_id = v_bot and created_at > now() - interval '1 day') > public.rule('bots.photos_mb_per_day') * 1048576::bigint then
    return 'no: ' || public.rule('bots.photos_mb_per_day') || ' MB of photos and voice messages a day at most';
  end if;
  if (select coalesce(sum(bytes), 0) + p_bytes from public.stored_files) > 9 * 1073741824::bigint then return 'no: there is no room left'; end if;
  v_name := v_bot || '/' || case when p_chat is null then '' else p_chat || '/' end || gen_random_uuid() || '.' || v_end;
  insert into public.stored_files (bucket, name, profile_id, bytes) values (v_bucket, v_name, v_bot, p_bytes);
  return v_name;
end $$;

/** Sends a voice message that was uploaded for this chat. [p_ms]: how long it is; [p_wave]: its shape, 8 to 64 numbers from 0 to f. */
create or replace function public.bot_voice(p_key text, p_chat uuid, p_voice text, p_ms int, p_wave text default null, p_reply_to bigint default null, p_once uuid default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if not public.can_send(p_chat, v_bot) then raise exception 'bot is not in this chat'; end if;
  if p_once is not null then
    select id into v_id from public.messages where sender_id = v_bot and chat_id = p_chat and client_id = p_once;
    if found then return v_id; end if;
  end if;
  perform porch_private.bot_slow(v_bot, 'messages', public.rule('bots.messages_per_minute'));
  if p_voice is null or p_voice !~ '[.](m4a|mp3|wav)$' or split_part(p_voice, '/', 2) <> v_bot::text or split_part(p_voice, '/', 3) <> p_chat::text
     or not exists (select 1 from public.stored_files where bucket = 'chat-media' and 'chat-media/' || name = p_voice) then
    raise exception 'voice message not found: upload it for this chat first';
  end if;
  if p_ms is null or p_ms < 1 or p_ms > 61000 then raise exception 'a voice message can be a minute at most, and p_ms says how long it is'; end if;
  if p_wave is not null and p_wave !~ '^[0-9a-f]{8,64}$' then raise exception 'p_wave is 8 to 64 numbers from 0 to f'; end if;
  insert into public.messages (chat_id, sender_id, body, reply_to, audio_url, audio_ms, audio_wave, client_id)
  values (p_chat, v_bot, '', p_reply_to, p_voice, p_ms, p_wave, p_once) returning id into v_id;
  return v_id;
end $$;

-- A sound can't be sent as a photo.
do $do$
declare d text := replace(pg_get_functiondef('public.bot_send(text,uuid,text,bigint,text,jsonb,uuid)'::regprocedure), chr(13), '');
begin
  if position('(jpg|png|webp|gif)' in d) = 0 then
    if position('if p_photo is not null and not (split_part' in d) = 0 then raise exception 'migration 192: bot_send looks different'; end if;
    execute replace(d, 'if p_photo is not null and not (split_part', $r$if p_photo is not null and not (p_photo ~ '[.](jpg|png|webp|gif)$' and split_part$r$);
  end if;
end $do$;

-- So that people can forward a bot's voice message: their app saves the copy, and calls an mp3 "audio/mp3".
update storage.buckets set allowed_mime_types = allowed_mime_types || array(select t from unnest(array['audio/wav', 'audio/mp3']) t where t <> all (allowed_mime_types))
 where id = 'chat-media' and allowed_mime_types is not null and not (allowed_mime_types @> array['audio/wav', 'audio/mp3']);

revoke all on function public.bot_voice(text, uuid, text, int, text, bigint, uuid), public.bot_file_add(text, uuid, bigint, text) from public;
grant execute on function public.bot_voice(text, uuid, text, int, text, bigint, uuid), public.bot_file_add(text, uuid, bigint, text) to anon, authenticated;   -- the key inside decides

notify pgrst, 'reload schema';
