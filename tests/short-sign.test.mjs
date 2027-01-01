import test from 'node:test';
import assert from 'node:assert/strict';
import { signOf, staysFor } from '../src/lib/shortSign.js';

// The same examples as ShortMessageTest.kt.
test('a tick for done, a small alert for trouble, nothing for the rest', () => {
  for (const s of ['Posted', 'Post deleted', 'Copied', 'Saved to your photos', 'Pinned to profile', 'Sent to Rina', 'Added to your story', 'Chat heads are on']) assert.equal(signOf(s), 'done', s);
  for (const s of ["Couldn't save it. Please try again.", "Your story wasn't shared. Tap your picture on Home to try again.", 'No internet', "That didn't work on this phone."]) assert.equal(signOf(s), 'trouble', s);
  for (const s of ['Write your question above.', 'You can attach up to 10 photos.', 'Porch is slow right now']) assert.equal(signOf(s), null, s);
});

test('long enough to read, longer with a button', () => {
  assert.deepEqual([staysFor('Posted'), staysFor('x'.repeat(40)), staysFor('x'.repeat(200)), staysFor('Posted', true)], [2400, 4000, 6500, 6000]);
});
