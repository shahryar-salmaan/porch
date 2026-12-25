const SAME = ['role', 'nickname', 'muted_until', 'cleared_id', 'request_state'];

/**
 * "Seen", heard straight from someone who has the chat open (before the database tells everyone). `heard`:
 * profile id -> { upTo, at }. Only for messages that are here (`newest` is the last), only for people in the
 * chat, and only forwards; a mark ahead of what's here waits a few seconds for the message. The app: `withSeen`.
 */
export function withSeen(members, heard, newest, now = Date.now()) {
  let changed = false;
  const next = members.map((m) => {
    const h = heard[m.profile?.id];
    if (!h || now - h.at >= 10000 || !(newest > 0) || ['pending', 'declined'].includes(m.request_state)) return m;
    const upTo = Math.min(h.upTo, newest);
    if (!(upTo > (m.last_read_id || 0))) return m;
    changed = true;
    return { ...m, last_read_id: upTo };
  });
  return changed ? next : members;
}

/**
 * The chat's members after a live change to one of them (a row of chat_members), or null when more than
 * "read up to here" or "delivered up to here" changed, or it is somebody new: then they have to be loaded.
 */
export function withReadMark(members, row) {
  const at = members.findIndex((m) => m.profile?.id === row?.profile_id);
  if (at < 0) return null;
  const m = members[at];
  // (a long value may be left out of a live update: then nothing says it changed)
  if (SAME.some((k) => row[k] !== undefined && String(row[k] ?? '') !== String(m[k] ?? ''))) return null;
  const next = [...members];
  next[at] = {
    ...m,
    last_read_id: Math.max(m.last_read_id || 0, row.last_read_id || 0),
    last_delivered_id: Math.max(m.last_delivered_id || 0, row.last_delivered_id || 0),
  };
  return next;
}
