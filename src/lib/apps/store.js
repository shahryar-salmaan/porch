import { useCallback, useEffect, useSyncExternalStore } from 'react';
import { supabase } from '../../supabase.js';
import { showError } from '../feedback.jsx';
import { viewAs } from '../viewAs.js';
import { changed, readAll } from './rows.js';

// The mini apps' rows (updates 063, 071 and 077), shared with the Android app. Nothing is kept in the browser:
// a shared computer shouldn't remember anyone's notes or money. A change shows at once and is saved behind it.
const APP_OF = { mini_notes: 'notes', mini_tasks: 'tasks', mini_events: 'calendar', wallet_accounts: 'wallet', wallet_entries: 'wallet', wallet_categories: 'wallet', wallet_plans: 'wallet' };
const STALE = 20000;
const tables = new Map();

function tableOf(name) {
  if (!tables.has(name)) tables.set(name, { name, who: null, shot: { rows: [], ready: false, error: null }, saved: new Map(), at: 0, loading: null, changes: 0, listeners: new Set() });
  return tables.get(name);
}
function show(table, next) { table.shot = { ...table.shot, ...next }; table.listeners.forEach((l) => l()); }

// The owner's read-only view: opening an app is written to the audit log first, or the database shows nothing.
const logged = new Map();
function logOpening(app) {
  if (!app) return Promise.reject({ message: 'read_only_view' }); // Streaks is never part of the view
  if (!logged.has(app)) {
    logged.set(app, supabase.rpc('owner_view_as_open_app', { p_session: viewAs.session, p_app: app }).then(({ error }) => {
      if (error) { logged.delete(app); throw error; }
    }));
  }
  return logged.get(app);
}

function load(table, who) {
  if (table.who !== who) {
    table.who = who; table.saved = new Map(); table.at = 0; table.loading = null;
    show(table, { rows: [], ready: false, error: null });
  }
  if (table.loading) return table.loading;
  const run = (async () => {
    try {
      if (viewAs) await logOpening(APP_OF[table.name]);
      for (;;) {
        const before = table.changes;
        const rows = await readAll((from, to) => supabase.from(table.name).select('*').eq('profile_id', who).eq('deleted', false).order('id').range(from, to));
        if (table.who !== who) return;
        if (before !== table.changes) { await line; continue; } // something was saved meanwhile: this answer may be older
        table.saved = new Map(rows.map((r) => [r.id, r]));
        table.at = Date.now();
        show(table, { rows, ready: true, error: null });
        return;
      }
    } catch (error) {
      if (table.who === who) show(table, { error });
    } finally { if (table.loading === run) table.loading = null; }
  })();
  table.loading = run;
  return run;
}

let line = Promise.resolve(); // changes are saved one after another, so an account is there before its first entry

/**
 * Adds or changes a row (give the whole row; `deleted: true` removes it). Shows at once; if it can't be saved
 * the change is undone and explained. Resolves to true when saved. `quiet` keeps the change on screen instead,
 * for a note still being written: the caller tries again.
 */
export function save(name, row, { quiet = false } = {}) {
  const table = tableOf(name);
  if (viewAs) { showError({ message: 'read_only_view' }); return Promise.resolve(false); }
  const who = table.who;
  const put = (r, id = row.id) => {
    const others = table.shot.rows.filter((x) => x.id !== id);
    show(table, { rows: !r || r.deleted ? others : [...others, r] });
  };
  const now = new Date().toISOString();
  const next = { created_at: now, ...row, updated_at: now };
  put(next);
  table.changes++;
  const work = line.then(async () => {
    const old = table.saved.get(row.id);
    if (!old && row.deleted) return true;
    const what = changed(old, row, who);
    if (!Object.keys(what).length) return true;
    let { error } = await (old ? supabase.from(name).update(what).eq('id', row.id) : supabase.from(name).upsert({ ...what, id: row.id }))
      .then((r) => r, (e) => ({ error: e }));
    if (table.who !== who) return !error;
    table.changes++;
    if (!error) { if (row.deleted) table.saved.delete(row.id); else table.saved.set(row.id, next); return true; }
    if (!quiet) {
      if (table.shot.rows.find((x) => x.id === row.id) === next || row.deleted) put(old || null);
      showError(/mini_app_full/.test(error.message) ? { message: 'mini_app_full' } : error);
    }
    return false;
  });
  line = work.catch(() => {});
  return work;
}

/** Many new or changed rows, 200 in a request. Resolves to the ones that were saved: all of them, or those before the error. */
export function saveMany(name, rows, onStep) {
  const table = tableOf(name);
  if (viewAs) { showError({ message: 'read_only_view' }); return Promise.resolve([]); }
  const who = table.who, done = [];
  const work = line.then(async () => {
    for (let i = 0; i < rows.length && table.who === who; i += 200) {
      const part = rows.slice(i, i + 200);
      const { error } = await supabase.from(name).upsert(part.map((r) => ({ ...changed(null, { ...r, deleted: false }, who), id: r.id, deleted: Boolean(r.deleted) }))).then((r) => r, (e) => ({ error: e }));
      if (error) { showError(/mini_app_full/.test(error.message) ? { message: 'mini_app_full' } : error); break; }
      done.push(...part); onStep?.(done.length);
    }
    if (table.who !== who || !done.length) return done;
    const now = new Date().toISOString(), all = new Map(table.shot.rows.map((r) => [r.id, r]));
    for (const r of done) {
      const next = { created_at: now, ...r, updated_at: now };
      if (r.deleted) { all.delete(r.id); table.saved.delete(r.id); } else { all.set(r.id, next); table.saved.set(r.id, next); }
    }
    table.changes++;
    show(table, { rows: [...all.values()] });
    return done;
  });
  line = work.catch(() => {});
  return work;
}

/** The rows of one mini app's table: { rows, ready, error, retry }. Freshened when you come back to the tab. */
export function useRows(name, who) {
  const table = tableOf(name);
  const subscribe = useCallback((l) => { table.listeners.add(l); return () => table.listeners.delete(l); }, [table]);
  const shot = useSyncExternalStore(subscribe, () => table.shot);
  useEffect(() => {
    const fresh = () => { if (document.visibilityState === 'visible' && (table.who !== who || Date.now() - table.at > STALE)) load(table, who); };
    fresh();
    document.addEventListener('visibilitychange', fresh);
    return () => document.removeEventListener('visibilitychange', fresh);
  }, [table, who]);
  const retry = useCallback(() => { show(table, { error: null }); load(table, who); }, [table, who]);
  return table.who === who ? { ...shot, retry } : { rows: [], ready: false, error: null, retry };
}
export const newId = () => crypto.randomUUID();
