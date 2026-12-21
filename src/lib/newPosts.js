// A ranked page can contain older posts that were previously lower in the feed.
// Only advertise an unseen, newer post that will be on the first page.
export function newOnFirstPage(shown, fresh, size) {
  const have = new Set(shown.map(i => i.post.id));
  const newest = shown.reduce((m, i) => i.post.created_at > m ? i.post.created_at : m, '');
  return fresh.slice(0, size).filter(p => !have.has(p.id) && p.created_at > newest);
}
