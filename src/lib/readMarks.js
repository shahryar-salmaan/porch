const SAME = ['role', 'nickname', 'muted_until', 'cleared_id', 'request_state'];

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
