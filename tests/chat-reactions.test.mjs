import test from 'node:test';
import assert from 'node:assert/strict';
import { forMessages, settle, withMine, withPending } from '../src/lib/chatReactions.js';

const row = (m, p, emoji) => ({ message_id: m, profile_id: p, emoji });
test('a reload without your new reaction does not hide it', () => {
  const late = { 7: [row(7, 'friend', '👍')] };
  assert.deepEqual(withPending(late, { 7: { emoji: '❤️' }, 8: { emoji: '😂' } }, 'me'),
    { 7: [row(7, 'friend', '👍'), row(7, 'me', '❤️')], 8: [row(8, 'me', '😂')] });
});
test('a reload that still has a reaction you took away does not bring it back', () => {
  assert.deepEqual(withPending({ 7: [row(7, 'me', '❤️')] }, { 7: { emoji: null } }, 'me'), { 7: [] });
});
test('nothing changes when the server already agrees', () => {
  const map = { 7: [row(7, 'me', '❤️'), row(7, 'friend', '👍')] };
  assert.equal(withMine(map, 7, 'me', '❤️'), map);
});
test('an older tap finishing keeps the newer one', () => {
  const first = { emoji: '👍' }, second = { emoji: '❤️' };
  assert.deepEqual(settle({ 7: second }, 7, first), { 7: second });
  assert.deepEqual(settle({ 7: second }, 7, second), {});
});
test('the usual reactions on a message end with a black tick, your own set stays yours', () => {
  const set = (list) => list.map((emoji) => ({ kind: emoji, emoji }));
  assert.deepEqual(forMessages(set(['❤️', '😆', '😮', '😢', '😡']), true).map((r) => r.emoji), ['❤️', '😆', '😮', '😢', '😡', '✔️']);
  assert.deepEqual(forMessages(set(['🔥', '❤️']), false).map((r) => r.emoji), ['🔥', '❤️']);
});
