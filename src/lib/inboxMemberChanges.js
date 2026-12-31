// Delivery is visible inside the open conversation, but the inbox only
// displays read receipts. Its listener must still receive every event.
const required = ['id', 'chat_id', 'profile_id', 'last_read_id', 'last_delivered_id',
  'hidden', 'request_state', 'cleared_id', 'muted_until', 'nickname', 'role', 'joined_at'];

// One bounded history per subscription. Realtime normally supplies only
// the primary key in "old", so fail open until a complete row is known.
export function inboxMemberChanges(limit = 512) {
  const prior = new Map();
  return (payload) => {
    const row = payload.new;
    if (payload.eventType !== 'UPDATE' || !row || !row.chat_id || !row.profile_id ||
        !Number.isSafeInteger(row.id) || !Number.isSafeInteger(row.last_delivered_id) ||
        !Number.isSafeInteger(row.last_read_id) ||
        !required.every((key) => Object.hasOwn(row, key))) {
      prior.clear();
      return true;
    }
    const before = prior.get(row.id);
    prior.delete(row.id);
    if (prior.size >= limit) prior.delete(prior.keys().next().value);
    prior.set(row.id, { ...row });
    // Never suppress a read marker, a setting change or an unknown field.
    if (!before || row.last_delivered_id <= before.last_delivered_id) return true;
    const keys = Object.keys(row);
    return keys.length !== Object.keys(before).length ||
      keys.some((key) => key !== 'last_delivered_id' &&
        (!Object.hasOwn(before, key) || row[key] !== before[key]));
  };
}
