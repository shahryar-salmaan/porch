import { createClient } from '@supabase/supabase-js';

const url = import.meta.env.VITE_SUPABASE_URL;
const key = import.meta.env.VITE_SUPABASE_ANON_KEY;

export const isConfigured = Boolean(url && key);
export const supabase = isConfigured ? createClient(url, key) : null;

// Where email links (confirm sign-up, reset password) should open.
// Inside the Android app the page address is internal, so the app build
// always sets VITE_SITE_URL to the website address.
export const siteUrl = import.meta.env.VITE_SITE_URL || window.location.origin;
