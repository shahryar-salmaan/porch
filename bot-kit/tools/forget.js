// "Forget that." / "Forget everything about me."
export default {
  name: 'forget',
  about: 'Forgets what you remember about this person, when they ask for it.',
  takes: { words: { type: 'string', description: 'a word from the thing to forget, or "everything"' } },
  needs: ['words'],
  where: 'alone',
  run(ctx, { words }) {
    const key = `facts:${ctx.from.id}`; const all = ctx.store.get(key, []); const word = String(words).toLowerCase();
    const left = word === 'everything' ? [] : all.filter((f) => !f.toLowerCase().includes(word));
    if (word === 'everything') ctx.bot.ai.talks.delete(ctx.chat.id);
    ctx.store.set(key, left.length ? left : null);
    return all.length === left.length && word !== 'everything' ? 'Nothing like that was remembered.' : 'Forgotten.';
  },
};
