// What the owner can give one person on the team or take away, in groups. The same as the Android app (StaffPowers.kt) and the
// database (porch_private.powers_to_give, update 194): change all three. Words: power_<key>, power_<key>_hint, powers_<group>.
export const POWER_GROUPS = [
  ['reports', 'flag', ['reports.view', 'reports.messages', 'reports.resolve']],
  ['removing', 'trash', ['content.remove', 'comments.remove', 'stories.remove', 'messages.remove']],
  ['people', 'people', ['users.view', 'users.email', 'users.restrict', 'users.suspend', 'users.ban']],
  ['answering', 'comment', ['appeals.handle', 'problems.handle', 'notice.send', 'announce.send']],
  ['signs', 'verified', ['verification.review', 'badges.manage']],
  ['porch', 'settings', ['stats.view', 'content.boost', 'bots.review', 'audit.view', 'roles.manage']],
];
export const POWER_DAYS = [1, 3, 7, 14, 30];

/** Choosing staff only with the admin role. */
export const powersFor = (keys, role) => keys.filter((k) => k !== 'roles.manage' || role === 'admin');

// What a power can't work without: these go on with it, and it goes off with them.
const NEEDS = { 'reports.messages': 'reports.view', 'reports.resolve': 'reports.view', 'messages.remove': 'reports.view',
  'users.email': 'users.view', 'users.restrict': 'users.view', 'users.suspend': 'users.view', 'users.ban': 'users.view' };

export function turnPower(on, key, yes) {
  const next = new Set(on);
  if (yes) { next.add(key); if (NEEDS[key]) next.add(NEEDS[key]); } else {
    next.delete(key);
    for (const [k, need] of Object.entries(NEEDS)) if (need === key) next.delete(k);
  }
  return next;
}
