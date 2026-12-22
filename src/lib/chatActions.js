// Small helpers for the chat menu: read/unread, mute, delete for me, voice upload.
import { supabase } from '../supabase.js';
import { shareInboxReads } from './chatInbox.js';

export const loadChatInbox = shareInboxReads(() => supabase.rpc('my_chats'));

export const isMuted = (until) => Boolean(until) && (until === 'infinity' || new Date(until) > new Date());

// hours: a number, or null for "until I turn it back on"; false unmutes.
export async function setMute(chatId, profileId, hours) {
  const muted_until = hours === false ? null : hours === null ? 'infinity' : new Date(Date.now() + hours * 3600e3).toISOString();
  return supabase.from('chat_members').update({ muted_until }).match({ chat_id: chatId, profile_id: profileId });
}

export async function markRead(chatId, profileId) {
  const { data } = await supabase.from('messages').select('id').eq('chat_id', chatId).order('id', { ascending: false }).limit(1);
  const last = data?.[0]?.id;
  if (!last) return { error: null };
  return supabase.from('chat_members').update({ last_read_id: last }).match({ chat_id: chatId, profile_id: profileId });
}

// Unread = move your "seen" point to just before the newest message from someone else.
export async function markUnread(chatId, profileId) {
  const { data } = await supabase
    .from('messages').select('id').eq('chat_id', chatId).neq('sender_id', profileId)
    .order('id', { ascending: false }).limit(1);
  const last = data?.[0]?.id;
  if (!last) return { error: null };
  return supabase.from('chat_members').update({ last_read_id: last - 1 }).match({ chat_id: chatId, profile_id: profileId });
}

export const clearChat = (chatId) => supabase.rpc('clear_chat', { p_chat: chatId });

export async function uploadVoice(profileId, blob, chatId) {
  const type = (blob.type || 'audio/webm').split(';')[0];
  const ext = type.includes('mp4') ? 'm4a' : type.includes('ogg') ? 'ogg' : 'webm';
  const path = `${profileId}/${chatId}/${Date.now()}-${Math.random().toString(36).slice(2, 8)}.${ext}`;
  const { error } = await supabase.storage.from('chat-media').upload(path, blob, { contentType: type });
  if (error) throw error;
  return 'chat-media/' + path;
}
