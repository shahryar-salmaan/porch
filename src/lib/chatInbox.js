// Match Android: message requests are never part of normal inbox filters.
export function chatInboxRows(chats, inbox = 'main', filter = 'all') {
  if (chats == null) return null;
  if (inbox === 'ignored') return chats;
  if (inbox === 'requests') return chats.filter((chat) => chat.request_state === 'pending');
  return chats.filter((chat) => chat.request_state !== 'pending'
    && (filter !== 'unread' || Number(chat.unread) > 0)
    && (filter !== 'groups' || chat.kind === 'group'));
}
