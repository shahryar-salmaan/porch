// Keep the original path for the audited view and servers before 170.
// Do not turn timeouts or permission errors into three more requests.
export async function loadProfileBundle(db, accountId, viewAs) {
  if (!viewAs) {
    const { data, error } = await db.rpc('my_profile_bundle', { p_account: accountId });
    if (error?.code !== 'PGRST202') {
      if (error) return { error };
      if (!Array.isArray(data?.owned) || !Array.isArray(data?.pages)) {
        return { error: { code: 'PROFILE_UNAVAILABLE' } };
      }
      return { owned: data.owned, pages: data.pages, settings: { active_profile: data.active } };
    }
  }
  const [{ data: owned, error }, { data: settings }, { data: pages }] = await Promise.all([
    db.from('profile_owners').select('is_main, profile:profiles(*)').eq('owner_id', accountId),
    db.from('account_settings').select('active_profile').eq('owner_id', accountId).maybeSingle(),
    db.from('page_admins').select('role, page:profiles!page_admins_page_id_fkey(*)').eq('owner_id', accountId),
  ]);
  return { owned, error, settings, pages };
}

// Your own profiles as this browser saw them last, so the page and the feed start at once instead of waiting for the
// server to say who you are (1 Jan 2027). The fresh answer always follows. Gone on sign-out, never in the owner's view.
const KEY = 'porch:me:';
/** The answer of the server as a list of profiles and the one in use, or null when there is none. */
export function whoAmI({ owned, settings, pages }) {
  const list = (owned || []).filter((o) => o.profile).map((o) => ({ ...o.profile, is_main: o.is_main }))
    .sort((a, b) => (b.is_main - a.is_main) || a.created_at.localeCompare(b.created_at));
  // Pages you run come after your profiles, so you can switch into them too.
  for (const pa of pages || []) if (pa.page) list.push({ ...pa.page, is_main: false, page_role: pa.role });
  const active = list.find((p) => p.id === settings?.active_profile) || list.find((p) => p.is_main) || list[0];
  return active ? { list, active: active.id } : null;
}
export function rememberedMe(accountId, store = globalThis.localStorage) {
  try {
    const was = JSON.parse(store.getItem(KEY + accountId));
    return was?.list?.some((p) => p.id === was.active) ? was : null;
  } catch { return null; }
}
export function rememberMe(accountId, me, store = globalThis.localStorage) {
  try { store.setItem(KEY + accountId, JSON.stringify(me)); } catch { /* full or blocked: it only starts a little later */ }
}
export function forgetMe(store = globalThis.localStorage) {
  try { for (const k of Object.keys(store)) if (k.startsWith(KEY)) store.removeItem(k); } catch { /* blocked */ }
}
