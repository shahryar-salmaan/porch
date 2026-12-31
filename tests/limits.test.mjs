import { test } from 'node:test';
import assert from 'node:assert/strict';
import { limitStopped, limitTitle } from '../src/lib/limits.js';

// the same examples as LimitsTest.kt
test('what is limited, in words', () => {
  assert.equal(limitTitle({ kind: 'limit', messages: true }), "You can't send messages");
  assert.equal(limitTitle({ kind: 'limit', messages: true, posts: true }), "You can't send messages or post");
  assert.equal(limitTitle({ kind: 'limit', messages: true, comments: true, posts: true }), "You can't send messages, comment or post");
  assert.equal(limitTitle({ kind: 'suspension' }), 'Your account is suspended');
  assert.equal(limitTitle({ kind: 'ban' }), 'Your account is banned');
});
test('which rule stopped it', () => {
  assert.equal(limitStopped('new row violates row-level security policy "restricted: no comments" for table "comments"'), "You can't comment for now. See why at the top of Home.");
  assert.equal(limitStopped('new row violates row-level security policy "restricted: no stories" for table "stories"'), "You can't post for now. See why at the top of Home.");
  assert.equal(limitStopped('new row violates row-level security policy for table "comments"'), null);
});
