// Search inside one chat. The database only lets chat members read its messages,
// so this asks it directly; no special function is needed.

/** The words to look for as a LIKE pattern: %, _, * and \ match only themselves (as one any-character). */
export function chatSearchPattern(q) {
  const words = String(q || '').trim().replace(/\s+/g, ' ');
  if (words.length < 2) return null;
  return `%${words.replace(/[%_*\\]/g, '_')}%`;
}

/** A short piece of the message around the first match, for the results list. */
export function searchSnippet(body, q, room = 40) {
  const text = String(body || '').replace(/\s+/g, ' ');
  const at = text.toLowerCase().indexOf(String(q || '').trim().toLowerCase());
  if (at < 0 || text.length <= room * 2) return text.slice(0, room * 2);
  const start = Math.max(0, at - room);
  const end = Math.min(text.length, at + q.trim().length + room);
  return `${start > 0 ? '…' : ''}${text.slice(start, end)}${end < text.length ? '…' : ''}`;
}

export const CHAT_SEARCH_LIMIT = 30;
// How many messages back a result can be and still be opened in place.
export const CHAT_JUMP_MAX = 2000;

// A search can stay open longer than a disappearing message. Use one timer for the next expiry.
export function liveMatches(rows, now) {
  let next = Infinity;
  const visible = rows.filter(row => {
    if (!row.expires_at) return true;
    const deadline = Date.parse(row.expires_at);
    if (!(deadline > now)) return false;
    next = Math.min(next, deadline);
    return true;
  });
  return { visible, next };
}
