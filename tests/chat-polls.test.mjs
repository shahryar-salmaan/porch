import test from 'node:test';
import assert from 'node:assert/strict';
import { pollQuestion, pollReady, tapped, votersOf, withVote } from '../src/lib/chatPolls.js';

const poll = { options: ['a', 'b'], multi: false, ended: false, votes: { x: [0], y: [1] } };

test('a vote moves, and a second tap takes it back', () => {
  assert.deepEqual(tapped(poll, 'x', 1), [1]);
  assert.deepEqual(tapped(poll, 'x', 0), []);
  assert.deepEqual(tapped({ ...poll, multi: true }, 'y', 0), [0, 1]);
  assert.deepEqual(votersOf(withVote(poll, 'x', [1]), 1), ['x', 'y']);
  assert.deepEqual(withVote(poll, 'x', []).votes, { y: [1] });
  assert.deepEqual(poll.votes, { x: [0], y: [1] });
});

test('a poll needs a question and two different choices', () => {
  assert.deepEqual(pollReady('Dinner?', [' Pizza ', '', 'Biryani']), ['Pizza', 'Biryani']);
  assert.equal(pollReady('', ['a', 'b']), null);
  assert.equal(pollReady('Dinner?', ['a', 'A ']), null);
  assert.equal(pollReady('Dinner?', ['a', '']), null);
  assert.equal(pollQuestion('📊 Dinner?'), 'Dinner?');
});
