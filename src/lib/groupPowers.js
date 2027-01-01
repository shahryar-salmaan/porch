// What you can do with someone in a group chat (database update 186 decides; the same in GroupPowers.kt).
// Admins add people, make admins and remove members. Only the creator takes another admin's role away or removes them,
// and nobody does that to the creator. An admin can stop being one; the creator first makes somebody else the creator.
// members: [{ role, creator, profile: { id, is_bot } }]
export function groupPowers(meId, m, members) {
  const mine = members.find((x) => x.profile.id === meId);
  if (mine?.role !== 'admin') return [];
  const bot = Boolean(m.profile.is_bot);
  if (m.profile.id === meId) return !m.creator && members.some((x) => x.profile.id !== meId && x.role === 'admin' && !x.profile.is_bot) ? ['stepDown'] : [];
  if (m.creator) return [];
  if (m.role === 'admin' && !bot && !mine.creator && members.some((x) => x.creator)) return [];
  return [m.role === 'admin' ? 'takeAdmin' : 'makeAdmin', mine.creator && !bot && 'makeCreator', 'remove'].filter(Boolean);
}

// The words to ask before leaving: whether somebody else becomes the creator.
export function leaveWords(meId, members) {
  const people = members.filter((m) => m.profile.id !== meId && !m.profile.is_bot);
  if (!members.some((m) => m.profile.id === meId && m.creator) || !people.length) return 'confirmLeave';
  return people.some((m) => m.role === 'admin') ? 'leaveCreatorAdmin' : 'leaveCreatorPerson';
}
