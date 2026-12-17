// Light / dark / automatic (follows the phone). Saved on this device only.
const KEY = 'porch-theme';

export function getTheme() {
  try {
    const v = window.localStorage.getItem(KEY);
    return v === 'light' || v === 'dark' ? v : 'auto';
  } catch {
    return 'auto';
  }
}

export function applyTheme(v = getTheme()) {
  if (typeof document === 'undefined') return;
  if (v === 'auto') document.documentElement.removeAttribute('data-theme');
  else document.documentElement.setAttribute('data-theme', v);
}

export function setTheme(v) {
  try {
    window.localStorage.setItem(KEY, v);
  } catch {
    // storage blocked: still apply for this visit
  }
  applyTheme(v);
}
