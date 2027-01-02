/** Admin, Bots: those whose name, username or maker holds every word looked for. findBots in BotsTab.kt does the same. */
export function findBots(bots, words) {
  const parts = words.toLowerCase().split(/\s+/).map((w) => w.replace(/^@/, '')).filter(Boolean);
  return bots.filter((b) => { const all = `${b.name} ${b.username} ${b.maker || ''}`.toLowerCase(); return parts.every((p) => all.includes(p)); });
}
