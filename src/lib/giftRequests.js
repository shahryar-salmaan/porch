// Supabase normally returns { data, error }, but a rejected fetch must also release the UI.
export async function resultOf(work) {
  try { return await work(); }
  catch (error) { return { data: null, error: error || new Error('network_error') }; }
}

// Keep long friend lists out of a single URL. Never present a partial list as complete.
export async function giftFriends(ids, read, signal) {
  const friends = [];
  for (let start = 0; start < ids.length; start += 80) {
    if (signal.aborted) return null;
    const { data, error } = await read(ids.slice(start, start + 80), signal);
    if (error) throw error;
    for (const p of data) if (!p.is_bot) friends.push(p);
  }
  if (signal.aborted) return null;
  return friends.sort((a, b) => a.display_name.localeCompare(b.display_name));
}

export function matchFriends(people, query) {
  return people.filter(p => !query || p.display_name.toLowerCase().includes(query)
    || p.username?.toLowerCase().includes(query)).slice(0, 100);
}
