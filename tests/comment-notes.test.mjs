import test from 'node:test';
import assert from 'node:assert/strict';
import { registerHooks } from 'node:module';
// (the muted words read the database client, which needs the website's settings)
registerHooks({ resolve: (s, c, next) => (s.endsWith('supabase.js') ? { url: 'data:text/javascript,export const supabase = {}', shortCircuit: true } : next(s, c)) });
const { askAnswer, joinComments, saidLine, takeAnswer } = await import('../src/lib/commentNotes.js');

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
test('what to answer is told once, for its own post only', () => {
  askAnswer(7, 5);
  assert.deepEqual([takeAnswer(7), takeAnswer(7)], [5, null]);
  askAnswer(7, 5);
  assert.deepEqual([takeAnswer(8), takeAnswer(7)], [null, null]);
});
