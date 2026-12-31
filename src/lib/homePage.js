// What your own Home works out without drawing anything. The Android app does the same (HomeLogic.kt, same examples in both tests).

export const greeting = (hour) => (hour >= 4 && hour < 12 ? 'home_morning' : hour >= 12 && hour < 17 ? 'home_afternoon' : 'home_evening');

/** The first word of a name; a name that starts with something very short ("Md. Rahim", "A K") stays whole. */
export function callName(name) {
  const whole = String(name || '').trim(), first = whole.split(/\s+/)[0];
  return first.replace(/\.+$/, '').length < 3 ? whole : first;
}

/** Chats on Home: `news` have something new (never muted ones or requests), `more` is how many others do; `recent` is who you wrote with last. */
export function homeChats(chats, now = Date.now()) {
  const mine = chats.filter((c) => (c.request_state || 'open') === 'open').sort((a, b) => ((a.last_message_at || '') < (b.last_message_at || '') ? 1 : -1));
  const fresh = mine.filter((c) => Number(c.unread) > 0 && !(Date.parse(c.muted_until || '') > now));
  return { news: fresh.slice(0, 3), more: Math.max(0, fresh.length - 3), recent: fresh.length ? [] : mine.filter((c) => c.last_message_at).slice(0, 5) };
}

/** The day in a few lines, [app, words, numbers]: how many and when, never a title or an amount (Home stands open for everyone to see). */
export function homeToday(tasks, late, events, now, bills) {
  const out = [];
  if (tasks) out.push(['tasks', `home_task${tasks === 1 ? '' : 's'}_${late === 0 ? 'today' : late === tasks ? 'late' : 'some'}`, { n: tasks, late }]);
  if (events.length) {
    const at = events.filter((e) => e && e.slice(0, 5) >= now).map((e) => e.slice(0, 5)).sort()[0];
    out.push(['calendar', `home_event${events.length === 1 ? '' : 's'}${at ? '_at' : ''}`, { n: events.length, at }]);
  }
  if (bills) out.push(['wallet', bills === 1 ? 'home_bill' : 'home_bills', { n: bills }]);
  return out;
}

export const HOME_PARTS = ['stories', 'chats', 'today', 'prayer', 'add'];
const KEY = 'porch-home-off:';
/** What someone took off their Home; kept in this browser, per profile. */
export function readOff(id) { try { return JSON.parse(localStorage.getItem(KEY + id)) || []; } catch { return []; } }
export function saveOff(id, off) { try { localStorage.setItem(KEY + id, JSON.stringify(off)); } catch { /* storage is blocked: only for this visit */ } }
