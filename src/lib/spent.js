/** Seconds as "45m" or "2h 5m". */
export const spent = (seconds) => {
  const m = Math.floor(seconds / 60);
  if (m < 1) return '<1m';
  return m < 60 ? `${m}m` : `${Math.floor(m / 60)}h${m % 60 ? ` ${m % 60}m` : ''}`;
};
