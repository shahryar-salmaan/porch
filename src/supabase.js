import { createClient } from '@supabase/supabase-js';

const url = import.meta.env.VITE_SUPABASE_URL;
const key = import.meta.env.VITE_SUPABASE_ANON_KEY;

// A recovery credential must not replace the normal signed-in session.
export async function recoverWithCode(email, token, password) {
  const temporary = createClient(url, key, { auth: {
    storageKey: 'porch-recovery-' + crypto.randomUUID(),
    persistSession: false, autoRefreshToken: false, detectSessionInUrl: false,
  } });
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
export const supabase = isConfigured ? createClient(url, key) : null;

// Where email links (confirm sign-up, reset password) should open.
// Inside the Android app the page address is internal, so the app build
// always sets VITE_SITE_URL to the website address.
export const siteUrl = import.meta.env.VITE_SITE_URL || window.location.origin;
