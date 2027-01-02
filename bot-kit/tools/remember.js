// "Remember that I like tea." Each person's things are kept apart, in data.json, and used only in the chat alone with them.
export default {
  name: 'remember',
  about: 'Keeps something for good that this person tells you about themselves or asks you to remember. Never passwords, codes or card numbers.',
  takes: { fact: { type: 'string', description: 'one short sentence' } },
  needs: ['fact'],
  where: 'alone',
  run(ctx, { fact }) {
    const key = `facts:${ctx.from.id}`; const all = ctx.store.get(key, []);
    ctx.store.set(key, [...all.filter((f) => f !== fact), String(fact).slice(0, 300)].slice(-50));
    return 'Remembered.';
  },
};
