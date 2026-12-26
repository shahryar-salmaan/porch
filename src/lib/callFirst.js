// A call belongs to the profile it was made with, so it ends when you switch or sign out. Everything that changes who you are asks here first.
import { callNow, finish } from './calls.js';
import { ask } from './feedback.jsx';
import { translate } from './i18n.jsx';

const on = () => { const c = callNow(); return Boolean(c && c.phase !== 'over'); };

/** True: no call is on (any more), go on. False: they stay in their call. */
export async function callFirst() {
  if (!on()) return true;
  if (!(await ask(translate('callFirst', { name: callNow().person.display_name }), { confirm: translate('callHangUp') }))) return false;
  // the server hears about it while you are still signed in as this profile
  await Promise.race([finish(), new Promise((r) => { setTimeout(r, 2500); })]);
  return true;
}

// Closing or reloading the page ends a call too: the browser asks in its own words.
if (typeof window !== 'undefined') window.addEventListener('beforeunload', (e) => { if (on()) e.preventDefault(); });
