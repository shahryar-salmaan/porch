// Match Android: message requests, answered with no or not at all, are never part of normal inbox filters.
export function chatInboxRows(chats, inbox = 'main', filter = 'all') {
  if (chats == null) return null;
  if (inbox === 'ignored') return chats;
  if (inbox === 'requests') return chats.filter((chat) => chat.request_state === 'pending');
  return chats.filter((chat) => !['pending', 'declined'].includes(chat.request_state)
    && (filter !== 'unread' || Number(chat.unread) > 0)
    && (filter !== 'groups' || chat.kind === 'group'));
}

/**
 * The chats list after the newest message `m` was seen in its chat: that chat says so, is read and stands first.
 * (The list you go back to shows this at once; the server's own answer follows.)
 */
export function withLast(chats, m, meId) {
  const chat = chats.find((c) => c.id === m.chat_id);
  if (!chat || !(m.id > 0) || m.deleted_at) return chats;
  const read = { ...chat, unread: 0 };
  if (chat.last_message_at && Date.parse(m.created_at) < Date.parse(chat.last_message_at)) return chats.map((c) => (c === chat ? read : c));
  const same = Date.parse(m.created_at) === Date.parse(chat.last_message_at || 0);
  const url = m.image_url || '';
  const now = {
    ...read, last_message_at: m.created_at, last_sender: m.sender_id, last_body: m.expires_at ? null : m.body,
    last_kind: m.expires_at ? 'temporary' : m.kind, last_has_image: Boolean(url), last_has_audio: Boolean(m.audio_url),
    last_gif: /\.gif$/i.test(url), last_sticker: url.includes('/stickers/'),
    last_seen: same ? chat.last_seen : false,
    last_sender_name: m.sender_id !== meId && m.sender_id === chat.last_sender ? chat.last_sender_name : null,
  };
  if (same) return chats.map((c) => (c === chat ? now : c));
  const rest = chats.filter((c) => c !== chat);
  const at = chat.request_state === 'pending' ? rest.findIndex((c) => c.request_state === 'pending') : 0;
  return at < 0 ? [...rest, now] : [...rest.slice(0, at), now, ...rest.slice(at)];
}
