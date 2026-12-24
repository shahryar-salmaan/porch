// publish(hidden) says "I'm here" and, on screen, brings back who else is.
// A hidden tab reports the visibility transition once, then stops polling.
export function watchPresenceVisibility({
  doc, publish, every = setInterval, clear = clearInterval,
}) {
  let visible = !doc.hidden;
  let stopped = false;
  let writing = false;
  let queued = false;

  async function write(urgent = false) {
    if (stopped) return;
    if (writing) {
      if (urgent) queued = true;
      return;
    }
    writing = true;
    try { await publish(!visible); }
    catch { /* The next foreground heartbeat can retry. */ }
    finally {
      writing = false;
      if (queued) {
        queued = false;
        write();
      }
    }
  }

  function visibilityChanged() {
    const next = !doc.hidden;
    if (next === visible) return;
    visible = next;
    write(true);
  }

  if (visible) write();
  const heartbeat = every(() => { if (visible) write(); }, 30000);
  doc.addEventListener('visibilitychange', visibilityChanged);

  return {
    refresh() { if (visible) write(true); },
    stop() {
      stopped = true;
      clear(heartbeat);
      doc.removeEventListener('visibilitychange', visibilityChanged);
    },
  };
}
