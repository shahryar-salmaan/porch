// Mirror ReactionsAsked on Android. A late answer must never clear a newer change.
export function reactionsAsked(now = Date.now) {
  let why = null;
  let revision = 0;
  const have = new Set();
  const dirty = new Set();
  return {
    get revision() { return revision; },
    changed(id) {
      revision++;
      if (id > 0) dirty.add(id);
      else why = null; // A delete without a usable key, or a gap in the subscription.
    },
    done(reason, ids, window = ids) {
      if (why !== reason) have.clear();
      why = reason;
      for (const id of ids) { have.add(id); dirty.delete(id); }
      const visible = new Set(window);
      for (const id of have) if (!visible.has(id)) have.delete(id);
    },
    needed(reason, messages) {
      return messages.filter((m) => m.id > 0 && (why !== reason || dirty.has(m.id)
        || (!have.has(m.id) && !(Math.abs(now() - Date.parse(m.created_at)) < 60000)))).map((m) => m.id);
    },
    covers(reason, messages) { return this.needed(reason, messages).length === 0; },
  };
}

export function replaceReactions(previous, ids, rows, visible) {
  const map = {};
  const replaced = new Set(ids);
  for (const id of visible) if (!replaced.has(id) && previous[id]) map[id] = previous[id];
  for (const r of rows) (map[r.message_id] ||= []).push(r);
  return map;
}
