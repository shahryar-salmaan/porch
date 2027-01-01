import test from 'node:test';
import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
// (the muted words read the database client, which needs the website's settings)
registerHooks({ resolve: (s, c, next) => (s.endsWith('supabase.js') ? { url: 'data:text/javascript,export const supabase = {}', shortCircuit: true } : next(s, c)) });
const { askComment, joinComments, saidLine, takeComment } = await import('../src/lib/commentNotes.js');

// The same examples as SaidItTest.kt
const at = '2027-01-01T10:00:00.123456+00:00';
const note = (kind, extra) => ({ id: 1, kind, post_id: 7, created_at: at, actor: { id: 'rafi' }, ...extra });
const comment = { id: 5, post_id: 7, author_id: 'rafi', created_at: at, body: 'Nice light!', image_url: null, comment_reactions: [{ emoji: 'love' }] };

test('the very same moment, post and person', () => {
  const said = (n) => joinComments([n], [comment])[0].said;
  assert.deepEqual(said(note('comment')), { id: 5, body: 'Nice light!', photo: false, mine: 'love' });
  assert.equal(said(note('comment_reply')).id, 5);
  assert.equal(said(note('like')), undefined);
  assert.equal(said(note('comment', { created_at: '2027-01-01T10:00:00.123457+00:00' })), undefined);
  assert.equal(said(note('comment', { actor: { id: 'mim' } })), undefined);
  assert.equal(said(note('comment', { post_id: 8 })), undefined);
});
test('its words, a photo, or nothing for a muted word', () => {
  assert.equal(saidLine({ body: ' Nice light! ' }, []), 'Nice light!');
  assert.equal(saidLine({ body: '', photo: true }, []), '📷 Photo');
  assert.equal(saidLine({ body: 'Nice light!' }, ['light']), null);
});
test('a reaction to your comment shows your comment, not the post', () => {
  const heart = { profile_id: 'rafi', created_at: at, comments: { id: 9, post_id: 7, body: 'Here you go', image_url: 'x' } };
  const said = (n) => joinComments([n], [comment], [heart])[0].said;
  assert.deepEqual(said(note('comment_reaction')), { id: 9, body: 'Here you go', photo: true, mine: null, yours: true });
  assert.equal(said(note('comment_reaction', { actor: { id: 'mim' } })), undefined);
  assert.equal(said(note('comment')).id, 5);
});
test('which comment to show is told once, for its own post only', () => {
  askComment(7, 5, true);
  assert.deepEqual([takeComment(7), takeComment(7)], [{ comment: 5, write: true }, null]);
  askComment(7, 5);
  assert.deepEqual([takeComment(8), takeComment(7)], [null, null]);
  askComment(7, 5);
  assert.deepEqual(takeComment(7), { comment: 5, write: false });
});
