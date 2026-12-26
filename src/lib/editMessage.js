/** Only your own words can be edited: not a photo or voice message alone, a poll, coins, a call, or something removed. */
export const canEdit = (m, meId) => Boolean(m && m.sender_id === meId && m.body && m.kind !== 'system' && !m.deleted_at && !m.poll && !m.coins && !m.call && !m.forwarded);

/** The message the up arrow edits: your newest one that can be. */
export const lastEditable = (messages, meId) => messages.findLast((m) => canEdit(m, meId)) || null;
