// The old shared list has no reliable owner. Never fall back to it.
export function historyKey(profileId, viewing) {
  return !viewing && profileId ? 'porch.searchHistory.' + profileId : null;
}

export function readHistory(key) {
  if (!key) return [];
  try {
    const values = JSON.parse(localStorage.getItem(key));
    return Array.isArray(values)
      ? [...new Set(values.filter(v => typeof v === 'string' && v.trim()))].slice(0, 10)
      : [];
  } catch { return []; }
}

export function saveHistory(key, values) {
  if (!key) return [];
  const next = [...new Set(values)].slice(0, 10);
  try {
    if (next.length) localStorage.setItem(key, JSON.stringify(next));
    else localStorage.removeItem(key);
  } catch { /* Storage can be disabled. The current screen still works. */ }
  return next;
}

// One instance per query and filter. Slow or cancelled reads cannot publish into another search.
export function searchPager(read, publish, limit = 20) {
  let rows = null;
  let offset = 0;
  let active = null;
  let more = true;
  async function load() {
    if (active || !more) return;
    const request = new AbortController();
    active = request;
    publish({ rows, more, busy: true });
    try {
      const { data, error } = await read(offset, limit, request.signal);
      if (request.signal.aborted) return;
      if (error) throw error;
      const page = data || [];
      const unique = new Map((rows || []).map(r => [r.kind + ':' + r.id, r]));
      for (const row of page) unique.set(row.kind + ':' + row.id, row);
      // Server offsets count raw rows, including overlaps between successive pages.
      offset += page.length;
      more = page.length === limit;
      rows = [...unique.values()];
      publish({ rows, more, busy: false });
    } catch (error) {
      if (!request.signal.aborted) publish({ rows, more, busy: false, error });
    } finally {
      if (active === request) active = null;
    }
  }
  return { load, cancel() { active?.abort(); active = null; } };
}
