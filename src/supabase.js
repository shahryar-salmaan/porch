import { createClient } from '@supabase/supabase-js';
import { translate } from './lib/i18n.jsx';
import { keepBeforeLink, makeAccounts } from './lib/accounts.js';
import { quietChannel, viewAs, viewFetch } from './lib/viewAs.js';

const url = import.meta.env.VITE_SUPABASE_URL;
const key = import.meta.env.VITE_SUPABASE_ANON_KEY;

// A client of its own, kept nowhere: what it signs in to never replaces the normal signed-in session.
const beside = () => createClient(url, key, { auth: {
  storageKey: 'porch-beside-' + crypto.randomUUID(),
  persistSession: false, autoRefreshToken: false, detectSessionInUrl: false,
} });

export async function recoverWithCode(email, token, password) {
  const temporary = beside();
  const { data, error } = await temporary.auth.verifyOtp({ type: 'recovery', email, token });
  if (error || !data.session) throw error || new Error();
  try {
    const update = await temporary.auth.updateUser({ password });
    if (update.error) throw update.error;
  } finally {
    await temporary.auth.signOut({ scope: 'local' }).catch(() => {});
  }
}

export const isConfigured = Boolean(url && key);
if (isConfigured && !viewAs) keepBeforeLink(localStorage, window.location.hash, `sb-${new URL(url).hostname.split('.')[0]}-auth-token`);
export const supabase = isConfigured ? createClient(url, key, viewAs ? { global: { fetch: viewFetch(viewAs) } } : undefined) : null;
if (supabase && viewAs) {
  // The owner's read-only view (lib/viewAs.js): your own sign-in stays, and nothing about it shows as theirs.
  supabase.channel = quietChannel;
  supabase.removeChannel = async () => 'ok';
  supabase.auth.getUser = async () => ({ data: { user: { email: translate('viewAsNotShown') } }, error: null });
  supabase.auth.signOut = async () => {
    const error = { message: 'read_only_view' };
    import('./lib/feedback.jsx').then((m) => m.showError(error));
    return { error };
  };
}

/** The accounts kept in this browser (none in the owner's read-only view). */
export const accounts = supabase && !viewAs ? makeAccounts({ store: localStorage, main: supabase, beside }) : null;

// Where email links (confirm sign-up, reset password) should open.
// Inside the Android app the page address is internal, so the app build
// always sets VITE_SITE_URL to the website address.
// On the website itself it is the address you are at (porch.bd, or the old one, which goes on working).
const atSite = window.location.protocol === 'https:' && window.location.hostname !== 'localhost';
export const siteUrl = (!atSite && import.meta.env.VITE_SITE_URL) || window.location.origin;
