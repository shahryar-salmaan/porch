// "Message info": who has seen a message, who has it on their device and who doesn't yet. Everything is known already,
// nothing is asked. The app says the same (MessageInfo.kt, same examples in both tests).

const open = (x) => !['pending', 'declined'].includes(x.request_state);

/** Nobody hears that someone waiting to answer a request, or who declined it, has read it: they are "not yet". Bots don't read. */
export function reached(m, members, meId) {
  const out = { seen: [], delivered: [], notYet: [] };
  for (const x of members) {
    const id = x.profile?.id;
    if (!id || id === meId || id === m.sender_id || x.profile.is_bot) continue;
    if (open(x) && (x.last_read_id || 0) >= m.id) out.seen.push(x);
    else if (open(x) && (x.last_delivered_id || 0) >= m.id) out.delivered.push(x);
    else out.notYet.push(x);
  }
  return out;
}

/** For your own messages everywhere, and in a group for everyone's. */
export const hasInfo = (m, meId, group) => m.id > 0 && !m.deleted_at && m.kind !== 'system' && (group || m.sender_id === meId);
