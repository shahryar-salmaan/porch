// Several accounts on one browser: "Add another account" keeps the one you use now, and switching needs no password.
// The sign-ins stay in this browser only; the server is never told which accounts are kept together.
// The Android app does the same in Accounts.kt.
const KEY = 'porch.accounts';
const LINK = 'porch.accounts.link';
export const MOST_ACCOUNTS = 5; // the one in use included

const problem = (code) => Object.assign(new Error(code), { code });
const card = (p) => ({ name: p?.display_name || '', username: p?.username || '', avatar: p?.avatar_url || null });

/** [store]: localStorage. [main]: the site's own client. [beside]: makes a client that never touches your sign-in. */
export function makeAccounts({ store, main, beside }) {
  const read = () => { try { const l = JSON.parse(store.getItem(KEY)); return Array.isArray(l) ? l.filter((a) => a?.id && a.session?.refresh_token) : []; } catch { return []; } };
  const write = (list) => store.setItem(KEY, JSON.stringify(list));
  const keep = (id, profile, session) => {
    const { access_token, refresh_token, expires_at } = session;
    write([{ id, ...profile, session: { access_token, refresh_token, expires_at } }, ...read().filter((a) => a.id !== id)]);
  };
  const others = (current) => read().filter((a) => a.id !== current);
  const drop = (id) => { if (read().some((a) => a.id === id)) write(read().filter((a) => a.id !== id)); };

  /** The new sign-in takes over. [me]: who you are now; none when nobody is signed in.
   *  Yours is saved first: if that fails (storage is full or off, or your sign-in can't be read just now), nothing changes. */
  async function change(session, me) {
    const { data } = await main.auth.getSession();
    if (me && !data.session) throw problem('account_not_kept');
    if (data.session) keep(data.session.user.id, card(me), data.session);
    const { error } = await main.auth.setSession({ access_token: session.access_token, refresh_token: session.refresh_token });
    if (error) throw error;
  }

  async function signOutBeside(client) { await client.auth.signOut({ scope: 'local' }).catch(() => {}); }

  /** Takes a sign-in made beside yours ([client]). */
  async function adopt(client, session, me) {
    const { data } = await main.auth.getSession();
    if (data.session?.user.id === session.user.id) { await signOutBeside(client); throw problem('account_same'); }
    await change(session, me);
  }

  async function add(email, password, me) {
    const client = beside();
    const { data, error } = await client.auth.signInWithPassword({ email, password });
    if (error) throw error;
    await adopt(client, data.session, me);
  }

  /** Renews a saved sign-in without touching yours. Throws 'account_expired' when it no longer works. */
  async function renew(saved) {
    const client = beside();
    const { data, error } = await client.auth.refreshSession({ refresh_token: saved.session.refresh_token });
    if (error || !data.session) {
      // no internet or a busy server: it may still work later
      if (error && !(error.status >= 400 && error.status < 500 && error.status !== 429)) throw error;
      drop(saved.id);
      throw problem('account_expired');
    }
    keep(saved.id, { name: saved.name, username: saved.username, avatar: saved.avatar }, data.session); // the old key stops working now
    return { client, session: data.session };
  }

  async function use(id, me) {
    const saved = read().find((a) => a.id === id);
    if (!saved) throw problem('account_expired');
    await change((await renew(saved)).session, me);
  }

  /** Takes an account off this browser and signs it out there. */
  async function forget(id) {
    const saved = read().find((a) => a.id === id);
    if (!saved) return;
    try { const { client } = await renew(saved); await signOutBeside(client); } catch { /* gone from here in any case */ }
    drop(id);
  }

  return { others, add, adopt, use, forget, drop, beside };
}

/** You made another account and must confirm its email: opening that link here must not push yours out. */
export function expectLink(store, id, me) { try { store.setItem(LINK, JSON.stringify({ id, ...card(me) })); } catch { /* private window */ } }

/** Before the site reads the link: keeps the sign-in it is about to replace. [key]: where that is stored. */
export function keepBeforeLink(store, hash, key) {
  try {
    const waiting = JSON.parse(store.getItem(LINK));
    if (!waiting || !/[#&]access_token=/.test(hash)) return;
    store.removeItem(LINK);
    const session = JSON.parse(store.getItem(key));
    if (session?.user?.id !== waiting.id) return;
    const { id, ...profile } = waiting;
    const { access_token, refresh_token, expires_at } = session;
    const list = JSON.parse(store.getItem(KEY)) || [];
    store.setItem(KEY, JSON.stringify([{ id, ...profile, session: { access_token, refresh_token, expires_at } }, ...list.filter((a) => a.id !== id)]));
  } catch { /* nothing to keep */ }
}
