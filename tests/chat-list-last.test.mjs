import test from 'node:test';
import assert from 'node:assert/strict';
import { withLast } from '../src/lib/chatInbox.js';
import { lastSeenText } from '../src/lib/lastSeen.js';

const at = (min) => new Date(Date.UTC(2026, 11, 24, 9, min)).toISOString();
const chats = [
  { id: 'a', last_message_at: at(5), last_body: 'old', last_sender: 'x', unread: 0 },
  { id: 'b', last_message_at: at(3), last_body: 'hey', last_sender: 'y', unread: 2, last_sender_name: 'Yes' },
];
const msg = (o) => ({ id: 9, chat_id: 'b', sender_id: 'me', body: 'hi', kind: 'text', created_at: at(6), ...o });

test('the message you just sent shows in the list, first and read', () => {
  const now = withLast(chats, msg(), 'me');
  assert.deepEqual(now.map((c) => c.id), ['b', 'a']);
  assert.equal(now[0].last_body, 'hi');
  assert.equal(now[0].unread, 0);
  assert.equal(now[0].last_sender_name, null);
});
test('a sticker, and a disappearing message, are told apart', () => {
  assert.equal(withLast(chats, msg({ image_url: 'https://x/photos/1/stickers/cat.webp', body: '' }), 'me')[0].last_sticker, true);
  const gone = withLast(chats, msg({ expires_at: at(50) }), 'me')[0];
  assert.deepEqual([gone.last_kind, gone.last_body], ['temporary', null]);
});
test('an older or deleted message changes nothing but the unread mark', () => {
  assert.equal(withLast(chats, msg({ created_at: at(1) }), 'me')[1].last_body, 'hey');
  assert.equal(withLast(chats, msg({ created_at: at(1) }), 'me')[1].unread, 0);
  assert.equal(withLast(chats, msg({ deleted_at: at(7) }), 'me'), chats);
  assert.equal(withLast(chats, msg({ chat_id: 'c' }), 'me'), chats);
});
test('last seen uses the same words as the app', () => {
  const t = (k, v = {}) => `${k}|${Object.values(v).filter(Boolean).join('|')}`;
  const now = new Date(2026, 11, 24, 15, 0);
  const say = (...a) => lastSeenText(new Date(...a), t, now);
  assert.equal(say(2026, 11, 24, 14, 55), 'seenMinutes|5');
  assert.equal(say(2026, 11, 24, 9, 40), 'seenToday|9:40 am');
  assert.equal(say(2026, 11, 23, 21, 5), 'seenYesterday|9:05 pm');
  assert.match(say(2026, 11, 3, 9, 0), /^seenDate\|3 Dec$/);
});
