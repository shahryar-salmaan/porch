// Name and branding live here, so renaming the app later is a one-file change.
// (Also update the <title> in index.html and public/manifest.webmanifest.)
// All other words shown in the app are in src/lib/i18n.jsx (English and Bangla).
export const APP = {
  name: 'Porch',
  // Where friends download the Android app (a public page, e.g. your public
  // releases repository's latest release). Set VITE_ANDROID_DOWNLOAD_URL.
  androidDownloadUrl: import.meta.env.VITE_ANDROID_DOWNLOAD_URL || '',
};

// Badges are awarded by the database (see supabase/schema.sql).
// This list only sets each one's icon; names are in i18n.jsx (b_<badge>).
export const BADGES = {
  founder: 'crown',
  early_member: 'sprout',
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
