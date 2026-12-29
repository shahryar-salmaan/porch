// The owner's read-only view (database update 102): this browser tab shows the whole site as one other
// person sees it, for serious matters only. The sign-in stays the owner's. Every request carries the view's
// id; the database then answers as that person and refuses every change. Other tabs stay yourself.
const KEY = 'porch-view-as';

function read() {
  try { return JSON.parse(sessionStorage.getItem(KEY)); } catch { return null; }
}

/** { session, account, profile, name } while a view is open in this tab, else null. */
export const viewAs = typeof sessionStorage === 'undefined' ? null : read();

export function openView(view) {
  sessionStorage.setItem(KEY, JSON.stringify(view));
  window.location.hash = '#/';
  window.location.reload(); // start fresh, so nothing of yours is still on screen
}

export function closeView() {
  sessionStorage.removeItem(KEY);
  window.location.hash = '#/admin/users';
  window.location.reload();
}

/** What a request may do during a view: 'them' (look, as them), 'self' (sign-in and pictures) or 'refuse'. */
export function viewRule(method, path) {
  const looking = method === 'GET' || method === 'HEAD';
  if (path.startsWith('/rest/v1/rpc/owner_view_as_')) return 'self';
  if (/\/rpc\/(mark_delivered|record_post_views)$/.test(path)) return 'refuse'; // sent by themselves while reading
  if (path.startsWith('/rest/v1/rpc/')) return 'them'; // most functions only read; the database stops the others
  if (path.startsWith('/rest/v1/')) return looking ? 'them' : 'refuse';
  if (path.startsWith('/auth/v1/')) return looking || path.endsWith('/token') ? 'self' : 'refuse';
  if (path.startsWith('/storage/v1/')) return looking || path.startsWith('/storage/v1/object/sign/') ? 'self' : 'refuse';
  return looking && !path.startsWith('/functions/v1/') ? 'self' : 'refuse';
}

const opened = new Map(); // chats whose opening is logged

/** The browser's fetch, kept to looking. A chat's messages are asked for only after its opening is logged. */
export function viewFetch(view, send = (...a) => fetch(...a)) {
  return async (input, init = {}) => {
    const url = new URL(typeof input === 'string' ? input : input.url || input);
    const headers = new Headers(init.headers || input.headers);
    const rule = viewRule((init.method || input.method || 'GET').toUpperCase(), url.pathname);
    if (rule === 'refuse') {
      return new Response(JSON.stringify({ message: 'read_only_view', msg: 'read_only_view', code: '25006' }),
        { status: 403, headers: { 'Content-Type': 'application/json' } });
    }
    if (rule === 'them') {
      const chat = url.pathname === '/rest/v1/messages' && /^eq\.(.+)$/.exec(url.searchParams.get('chat_id') || '')?.[1];
      if (chat) {
        if (!opened.has(chat)) {
          opened.set(chat, send(`${url.origin}/rest/v1/rpc/owner_view_as_open_chat`, {
            method: 'POST', headers: { apikey: headers.get('apikey'), Authorization: headers.get('Authorization'), 'Content-Type': 'application/json' },
            body: JSON.stringify({ p_session: view.session, p_chat: chat }),
          }).then((r) => r.ok));
        }
        if (!(await opened.get(chat).catch(() => false))) opened.delete(chat); // try again next time
      }
      headers.set('x-porch-view', view.session);
    }
    return send(input, { ...init, headers });
  };
}

/** A live connection that does nothing: typing signals and live updates belong to your own sign-in. */
export function quietChannel() {
  const c = { on: () => c, subscribe: () => c, unsubscribe: async () => 'ok', send: async () => 'ok', track: async () => 'ok', untrack: async () => 'ok', presenceState: () => ({}) };
  return c;
}

/** Site settings kept in this browser (search history, closed notices...) are yours: don't change them. */
if (viewAs) {
  const store = window.Storage.prototype;
  const { getItem: get, setItem: set, removeItem: remove } = store;
  const mine = (where, key) => where === window.localStorage && !String(key).startsWith('sb-');
  store.getItem = function (key) { return mine(this, key) && (key === 'porch.searchHistory' || String(key).startsWith('porch.searchHistory.')) ? null : get.call(this, key); };
  store.setItem = function (key, value) { if (!mine(this, key)) set.call(this, key, value); };
  store.removeItem = function (key) { if (!mine(this, key)) remove.call(this, key); };
}
