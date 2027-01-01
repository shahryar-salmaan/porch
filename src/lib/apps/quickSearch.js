const longest = 20 * 60_000;
const offerTime = 40_000;

// The queue belongs to the profile. Stop can find a player just as a search
// closes, so share one stop request between visibility changes and Close.
export function startSearch({ began, find, stop, leave, offer, close, hidden, error }) {
  const expires = began + longest;
  const opened = new Set();
  const released = new Set();
  let queued = false;

  async function release(id) {
    if (!id || opened.has(id) || released.has(id)) return;
    released.add(id);
    await leave(id, opened);
  }
  let done = false, fresh = true, misses = 0, match, ticket, timer, deadline, stopping;

  function pause() {
    clearTimeout(timer);
    ticket?.abort();
    ticket = null;
    if (queued) stopping ??= stop().catch(e => { error(e); });
    return stopping;
  }

  async function finish(reason) {
    if (done) return;
    done = true;
    clearTimeout(deadline);
    const pending = pause();
    close(reason, match);
    const id = match || await pending;
    if (reason !== 'play') await release(id).catch(error);
  }

  function found(id) {
    if (done || match) return;
    clearTimeout(timer);
    // A player found in the last seconds still gets the entire Play window.
    clearTimeout(deadline);
    match = id;
    if (opened.has(id)) return finish('play');
    offer(id);
    timer = setTimeout(async () => {
      if (Date.now() >= expires) return finish('timeout');
      offer(null);
      fresh = true;
      try {
        await pause();
        if (done) return;
        await release(id);
      } catch (e) { error(e); return finish('error'); }
      match = null;
      if (!done) schedule();
    }, offerTime);
  }

  async function check() {
    if (done || hidden() || match || ticket) return;
    if (Date.now() >= expires) return finish('timeout');
    queued = true;
    stopping = null;
    const request = ticket = new AbortController();
    try {
      const id = await find(fresh, request.signal);
      if (request.signal.aborted) return;
      fresh = false;
      misses = 0;
      if (id) return found(id);
    } catch (e) {
      if (request.signal.aborted) return;
      if (++misses >= 3) { error(e); return finish('error'); }
    } finally {
      if (ticket === request) ticket = null;
    }
    // The queue expires after 12 seconds. Board polling backs off separately.
    timer = setTimeout(check, Date.now() - began < 60_000 ? 5000 : 10000);
  }

  function schedule() {
    clearTimeout(deadline);
    deadline = setTimeout(() => finish('timeout'), Math.max(0, expires - Date.now()));
    timer = setTimeout(check, 0);
  }

  schedule();
  return {
    finish,
    opened(id) {
      if (!id) return;
      opened.add(id);
      if (match === id) finish('play');
    },
    async visibility() {
      if (done || match) return;
      if (hidden()) {
        const id = await pause();
        if (id) found(id);
      } else {
        await stopping;
        check();
      }
    },
    dispose() {
      done = true;
      clearTimeout(timer);
      clearTimeout(deadline);
      ticket?.abort();
    },
  };
}
