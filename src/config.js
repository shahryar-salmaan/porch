// Name and branding live here, so renaming the app later is a one-file change.
// (Also update the <title> in index.html and public/manifest.webmanifest.)
// All other words shown in the app are in src/lib/i18n.jsx (English and Bangla).
export const APP = {
  name: 'Porch',
  // The PUBLIC GitHub repository the Android build publishes each APK to (see ANDROID.md).
  // The download page (#/download) and the app's update check read its latest release.
  releasesRepo: import.meta.env?.VITE_RELEASES_REPO || 'shahryar-salmaan/porch-releases',
  // Porch's file helper at Cloudflare (cloudflare/README.md). Set to nothing, files are saved at and come from Supabase.
  // The Android app has the same address in android/app/build.gradle.kts (PHOTOS_URL).
  photosUrl: import.meta.env?.VITE_PHOTOS_URL ?? 'https://porch-photos.porch-bd.workers.dev',
};

// Badges are awarded by the database (see supabase/schema.sql).
// This list only sets each one's icon; names are in i18n.jsx (b_<badge>).
export const BADGES = {
  founder: 'crown',
  early_supporter: 'sprout',
  bot_developer: 'bot',
};

// Icons staff can pick for a new badge.
export const BADGE_ICONS = ['star', 'award', 'trophy', 'crown', 'sprout', 'bot', 'zap', 'heart', 'camera', 'pen',
  'music', 'code', 'gamepad', 'sparkles', 'flame', 'rocket', 'shield', 'verified'];

// Status dot colours; names are in i18n.jsx (st_<state>).
export const STATUS_COLOR = {
  online: '#2e9e5b',
  away: '#e0a526',
  dnd: '#d64545',
  playing: '#7b5cd6',
  offline: '#9aa0a6',
  invisible: '#9aa0a6',
};

export const POST_MAX = 5000;

// The version of the Terms and Privacy Policy (src/components/Legal.jsx) that new accounts agree to.
export const TERMS_VERSION = '2026-12-26';
