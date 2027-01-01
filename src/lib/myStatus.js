// Your own status. The server is what keeps "Do not disturb" quiet (database update 175); here is only when it ends.
// The same rules as MyStatus.kt in the Android app.
import { useEffect, useSyncExternalStore } from 'react';

let until = null; // when "Do not disturb" ends by itself (null: when you turn it off); only you know this
const seen = new Set();
const tell = (v) => { until = v; seen.forEach((f) => f()); };
export const useQuietUntil = () => useSyncExternalStore((f) => { seen.add(f); return () => seen.delete(f); }, () => until);

export const isOver = (status, end, now = Date.now()) => status === 'dnd' && end != null && Date.parse(end) <= now;

/** The next eight o'clock in the morning. */
export function morning(now = new Date()) {
  const d = new Date(now); d.setHours(8, 0, 0, 0);
  if (d <= now) d.setDate(d.getDate() + 1);
  return d;
}

/** "until 23:15", "until tomorrow 08:00", "until Sat 08:00"; empty without an end. */
export function untilText(end, t, now = new Date(), clock = (d) => d.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })) {
  if (!end) return '';
  const at = new Date(end), day = (d) => Math.round(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 864e5), n = day(at) - day(now);
  return `${t('ms_until')} ${n <= 0 ? '' : n === 1 ? `${t('ms_tomorrow')} ` : `${at.toLocaleDateString('en-GB', { weekday: 'short' })} `}${clock(at)}`;
}

export async function setMyStatus(supabase, status, end = null) {
  const { error } = await supabase.rpc('set_status', { p_status: status, p_until: end ? new Date(end).toISOString() : null });
  if (!error) tell(status === 'dnd' && end ? new Date(end).toISOString() : null);
  return error;
}

/** Learns when it ends, and ends it on time while Porch is open or when it opens again. */
export function useStatusClock(supabase, me, refreshMe, off) {
  const end = useQuietUntil(), id = me?.id, dnd = !off && me?.status === 'dnd';
  useEffect(() => {
    if (!dnd) return;
    supabase.from('notification_prefs').select('quiet_until').eq('profile_id', id).maybeSingle().then(({ data }) => tell(data?.quiet_until || null), () => {});
  }, [supabase, id, dnd]);
  useEffect(() => {
    if (!dnd || !end) return undefined;
    let busy = false;
    const look = async () => { if (busy || !isOver('dnd', end)) return; busy = true; if (!await setMyStatus(supabase, 'auto')) refreshMe(); busy = false; };
    look();
    const timer = setInterval(look, 15000);
    return () => clearInterval(timer);
  }, [supabase, dnd, end, refreshMe]);
}
