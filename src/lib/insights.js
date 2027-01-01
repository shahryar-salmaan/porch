// How the owner's numbers are written (database update 151). The Android app does the same (Insights.kt).
const region = (code) => { try { return new Intl.DisplayNames(['en'], { type: 'region' }).of(code); } catch { return code; } };
/** "BD" → "Bangladesh"; "Dhaka, BD" → "Dhaka, Bangladesh". */
export function placeName(name) {
  const m = /^(?:(.*), )?([A-Z]{2})$/.exec(name);
  return m ? (m[1] !== undefined ? `${m[1]}, ` : '') + region(m[2]) : name;
}
export function hourName(h) {
  const x = h % 24;
  if (x === 0) return '12 am';
  return x === 12 ? '12 pm' : x < 12 ? `${x} am` : `${x - 12} pm`;
}
export function percent(n, of) {
  if (of <= 0) return '0%';
  const p = (n * 100) / of;
  return p > 0 && p < 1 ? '<1%' : `${Math.round(p)}%`;
}
const CAN_UNDO = new Set(['user.suspended', 'user.banned', 'user.unbanned', 'user.restrict', 'verification.set', 'verification.removed', 'verification.approved', 'staff.role_changed', 'staff.powers_changed', 'coins.given', 'coins.taken', 'bot.paused', 'bot.resumed',
  'badge.give', 'badge.take', 'rule.set', 'post.boost', 'profile.reach', 'content.post_removed', 'content.comment_removed']);
/** Lines the owner can turn back; the database decides (`owner_undo`). The same list is in AuditLog.kt. */
export function canUndo(r) {
  return r.result === 'ok' && !r.undone_at && (CAN_UNDO.has(r.action) || (r.action === 'report.remove' && !!(r.details?.post_id || r.details?.comment_id)));
}
