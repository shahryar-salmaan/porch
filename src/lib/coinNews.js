// What a notice about coins (update 108) says, or null for any other message.
export function coinNews(notice) {
  if (notice?.kind !== 'coins') return null;
  const amount = Number(/\d+/.exec(notice.title)?.[0]);
  if (!amount) return null;
  const [words, ...rest] = notice.body.split('\n\n');
  return {
    amount,
    taken: notice.title.endsWith('taken back'),
    fromPorch: /^(A gift from the Porch team|The Porch team)/.test(words),
    post: notice.title.startsWith('Your post'),
    words: words.replace(/\.$/, ''),
    quote: rest.join('\n\n').trim().replace(/^"|"$/g, ''), // their note, or the start of the post
  };
}
