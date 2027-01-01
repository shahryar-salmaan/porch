// Small words for collecting coins (update 190). The same as in the Android app (Collect.kt, CoinsTab.kt): same examples in both tests.

const DAY = 864e5;

/** When this week's quests end: "until Sunday", "until tonight". */
export function weekEnds(iso, now = new Date()) {
  if (!iso) return '';
  const last = new Date(new Date(iso).getTime() - 1000);
  const day = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const away = Math.round((day(last) - day(now)) / DAY);
  return away === 0 ? 'until tonight' : away === 1 ? 'until tomorrow' : `until ${last.toLocaleDateString('en', { weekday: 'long' })}`;
}

/** How long a gift can still be claimed. */
export function endsIn(iso, now = new Date()) {
  if (!iso) return '';
  const left = new Date(iso) - now, hours = Math.floor(left / 36e5);
  if (left <= 0) return 'over';
  if (hours < 1) return 'ends within the hour';
  if (hours === 1) return 'ends in 1 hour';
  return hours < 48 ? `ends in ${hours} hours` : `ends in ${Math.floor(hours / 24)} days`;
}

/** Where a quest can be done. */
export const questPlace = (goal, username) => ({ play: '#/apps/games', talk: '#/chats', picture: `#/u/${username}`, follow: '#/search' })[goal] || '#/';

/** One plain sentence: are coins piling up? */
export function supplySays(month) {
  const made = Number(month.made), gone = Number(month.shop) + Number(month.taken);
  if (!made && !gone) return 'No coins came in or went in the last 30 days.';
  if (made > gone * 2 && made >= 1000) return 'Many more coins came in than went in the last 30 days. They pile up: new things in the shop help, or smaller gifts.';
  if (made > gone) return 'A few more coins came in than went in the last 30 days.';
  return 'People spend about as much as they get, or more.';
}
