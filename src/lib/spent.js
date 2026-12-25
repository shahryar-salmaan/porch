/** Seconds as "45m" or "2h 5m". */
export const spent = (seconds) => {
  const m = Math.floor(seconds / 60);
  if (m < 1) return '<1m';
  return m < 60 ? `${m}m` : `${Math.floor(m / 60)}h${m % 60 ? ` ${m % 60}m` : ''}`;
};

/** The day time in Porch is counted from, when that is less than 30 days ago (after that it need not be said). */
export const countedFrom = (since, today = new Date()) =>
  (since && (today - new Date(`${since}T00:00:00`)) / 86400000 < 29 ? since : null);
