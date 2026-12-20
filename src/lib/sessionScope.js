import { isAuthRetryableFetchError } from '@supabase/supabase-js';

// Supabase sends INITIAL_SESSION(null) both when signed out and when a
// refresh failed offline. Recheck outside the auth callback's lock. Never
// let a late probe override a newer sign-out, sign-in or token refresh.
export function watchSession(auth, onSession, onOffline) {
  let generation = 0;
  let timer;
  const { data } = auth.onAuthStateChange((event, session) => {
    const current = ++generation;
    clearTimeout(timer);
    if (event !== 'INITIAL_SESSION' || session) {
      onSession(session, event);
      return;
    }
    timer = setTimeout(async () => {
      try {
        const result = await auth.getSession();
        if (current !== generation) return;
        if (isAuthRetryableFetchError(result.error)) onOffline();
        else onSession(result.error ? null : result.data.session, event);
      } catch {
        if (current === generation) onOffline();
      }
    }, 0);
  });
  return () => {
    generation++;
    clearTimeout(timer);
    data.subscription.unsubscribe();
  };
}

// A signed-in view may refresh its current identity, but must never turn
// into another profile in-place with the previous chat and drafts mounted.
export function profileScope() {
  let active;
  let generation = 0;
  let closed = false;
  return {
    begin() {
      const request = ++generation;
      return () => !closed && request === generation;
    },
    get active() { return active; },
    accept(id) {
      if (closed || !id || (active && active !== id)) return false;
      active = id;
      return true;
    },
    close() {
      if (closed) return false;
      closed = true;
      return true;
    },
    get closed() { return closed; },
  };
}

export async function stillActive(client, profileId, alive) {
  if (!alive()) return false;
  try {
    const { data, error } = await client.rpc('me');
    return alive() && !error && data === profileId;
  } catch {
    return false;
  }
}

// Notification links stay in a fragment so profile and conversation ids
// never go to the hosting service. Discard stale and malformed targets.
export function notificationRoute(hash, myId) {
  const [, , owner, target] = hash.split('/');
  if (owner !== myId || !target) return '#/';
  try {
    const link = decodeURIComponent(target);
    return /^#\/(alerts|[cp]\/[\da-f-]+)$/i.test(link) ? link : '#/';
  } catch {
    return '#/';
  }
}
