// "Active 5 min ago", "Last seen today at 9:40 pm", "Last seen 3 Dec": the same words as the Android app.
export function lastSeenText(iso, t, now = new Date()) {
  const at = new Date(iso);
  if (Number.isNaN(at.getTime())) return '';
  const mins = Math.floor((now - at) / 60000);
  if (mins < 1) return t('seenJustNow');
  if (mins < 60) return t('seenMinutes', { n: mins });
  const time = at.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' }).toLowerCase();
  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  if (at.toDateString() === now.toDateString()) return t('seenToday', { time });
  if (at.toDateString() === yesterday.toDateString()) return t('seenYesterday', { time });
  if (mins < 7 * 24 * 60) return t('seenDay', { day: at.toLocaleDateString('en-GB', { weekday: 'long' }), time });
  return t('seenDate', { date: at.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: at.getFullYear() === now.getFullYear() ? undefined : 'numeric' }) });
}
