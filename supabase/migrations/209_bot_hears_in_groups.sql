-- 209: a bot hears its maker's voice messages in groups too, but only an answer to one of the bot's own messages (the owner's wish,
-- 2 Jan 2027, for Lily). So the maker says each time that it is meant for the bot. Everything else from 208 stays: the same switch,
-- only what the maker spoke themselves, never anybody else's voice, never a forwarded message.
-- Safe to run more than once.
begin;

/** A voice message this bot may listen to: its file, or null. */
create or replace function porch_private.bot_voice_of(p_bot uuid, p_message bigint)
returns text language sql stable security definer set search_path = '' as $$
  select m.audio_url from public.messages m
    join public.chats c on c.id = m.chat_id
    join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = p_bot
    join porch_private.bot_apps a on a.bot = p_bot and a.app = 'voice' and a.profile = m.sender_id
    join public.bots b on b.profile_id = p_bot
    join public.profile_owners o on o.profile_id = a.profile and o.owner_id = b.owner_id
   where m.id = p_message
     and (c.kind = 'direct' or exists (select 1 from public.messages q where q.id = m.reply_to and q.chat_id = m.chat_id and q.sender_id = p_bot))
     and m.audio_url is not null and not m.forwarded and m.deleted_at is null and m.created_at >= cm.joined_at and (m.expires_at is null or m.expires_at > now())
     -- the file is the one they spoke: in their own folder, in this chat
     and m.audio_url like 'chat-media/' || m.sender_id || '/' || m.chat_id || '/%'
$$;
revoke execute on function porch_private.bot_voice_of(uuid, bigint) from public, anon, authenticated;

commit;
