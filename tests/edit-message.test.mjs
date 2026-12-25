import test from 'node:test';
import assert from 'node:assert/strict';
import { lastEditable } from '../src/lib/editMessage.js';

test('the up arrow edits your newest message that has words', () => {
  const list = [
    { id: 1, sender_id: 'me', body: 'first' }, { id: 2, sender_id: 'me', body: 'second' }, { id: 3, sender_id: 'sam', body: 'theirs' },
    { id: 4, sender_id: 'me', body: '', image_url: 'a.jpg' }, { id: 5, sender_id: 'me', body: 'Where?', poll: {} },
    { id: 6, sender_id: 'me', body: '5 coins', coins: 5 }, { id: 7, sender_id: 'me', body: 'gone', deleted_at: 'x' }, { id: 8, sender_id: 'me', body: 'joined', kind: 'system' },
  ];
  assert.equal(lastEditable(list, 'me').id, 2);
  assert.equal(lastEditable(list, 'nobody'), null);
  assert.equal(lastEditable([], 'me'), null);
});
