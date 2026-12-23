const PAGE = 1000;
/** Every page of a list. `ask(from, to)` is one request. */
export async function readAll(ask) {
  const all = [];
  for (;;) {
    const { data, error } = await ask(all.length, all.length + PAGE - 1);
    if (error) throw error;
    all.push(...data);
    if (data.length < PAGE) return all;
  }
}

const OWN = new Set(['id', 'profile_id', 'created_at', 'updated_at']); // the database looks after these
/** What to send for a row: everything when it's new, only what differs when it isn't (a phone may have changed the rest). */
export function changed(old, row, who) {
  const out = {};
  if (row.deleted) return { deleted: true };
  for (const [k, v] of Object.entries(row)) if (!OWN.has(k) && v !== undefined && (!old || JSON.stringify(old[k]) !== JSON.stringify(v))) out[k] = v;
  return old ? out : { ...out, profile_id: who };
}
