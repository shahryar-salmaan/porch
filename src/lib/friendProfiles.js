// App gives each refreshed friendship list its own Set. A new list, account
// or profile therefore never borrows the previous one's profile rows.
export function shareFriendProfiles(load, now = Date.now) {
  const lists = new WeakMap();
  return (friends, limit = friends.size) => {
    const count = Math.min(limit, friends.size);
    if (!count) return Promise.resolve({ data: [] });
    const last = lists.get(friends);
    if (last?.count === count && now() - last.at < 15000) return last.answer;
    const answer = Promise.resolve(load([...friends].slice(0, count)));
    const forget = () => {
      if (lists.get(friends)?.answer === answer) lists.delete(friends);
    };
    lists.set(friends, { count, answer, at: now() });
    answer.then(({ error }) => { if (error) forget(); }, forget);
    return answer;
  };
}
