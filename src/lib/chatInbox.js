// Match Android: message requests are never part of normal inbox filters.
export function chatInboxRows(chats, inbox = 'main', filter = 'all') {
  if (chats == null) return null;
  if (inbox === 'ignored') return chats;
  if (inbox === 'requests') return chats.filter((chat) => chat.request_state === 'pending');
  return chats.filter((chat) => chat.request_state !== 'pending'
    && (filter !== 'unread' || Number(chat.unread) > 0)
    && (filter !== 'groups' || chat.kind === 'group'));
}

// Share an in-progress inbox read between the inbox and navigation badge.
// A different viewer or realtime revision starts its own read; don't cache
// settled results. An explicit refresh after a mutation starts a new read.
export function shareInboxReads(fetchInbox) {
  const pending = new Map();
  return (accountId, profileId, revision, fresh = false) => {
    const key = JSON.stringify([accountId, profileId, revision]);
    const shared = pending.get(key);
    if (shared && !fresh) return shared;
    const request = Promise.resolve().then(fetchInbox).finally(() => {
      if (pending.get(key) === request) pending.delete(key);
    });
    pending.set(key, request);
    return request;
  };
}
