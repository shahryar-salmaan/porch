import test from 'node:test';
import assert from 'node:assert/strict';
import { porchLabel, sharedProfileName } from '../src/lib/porchLinks.js';
import { addPhotos, canForward } from '../src/lib/forward.js';
import { countedFrom, spent } from '../src/lib/spent.js';

const site = 'https://porch-alpha.vercel.app';
test('a link to a profile is shown as the person', () => {
  assert.equal(sharedProfileName(` ${site}/#/u/Nadia `), 'nadia');
  assert.equal(sharedProfileName(`look ${site}/#/u/nadia`), null, 'with words it stays a message');
  assert.equal(sharedProfileName('https://example.com/#/u/nadia'), null, 'another site is not Porch');
  assert.equal(porchLabel(`${site}/#/u/nadia`), '@nadia');
  assert.equal(porchLabel(`${site}/#/p/12`), 'Porch post');
  assert.equal(porchLabel('https://example.com/'), null);
});

test('what can be forwarded (the app: Message.canBeForwarded)', () => {
  const photo = { body: '', image_url: 'chat-media/a/b/1.jpg', additional_image_urls: ['chat-media/a/b/2.jpg'] };
  assert.equal(canForward(photo), true);
  assert.equal(canForward({ body: 'hi' }), true);
  assert.equal(canForward({ body: '', audio_url: 'chat-media/a/b/1.m4a' }), true);
  assert.equal(canForward({ ...photo, expires_at: '2026-12-25' }), false);
  assert.equal(canForward({ ...photo, sending: true }), false);
  assert.equal(canForward({ ...photo, deleted_at: 'x' }), false);
  assert.equal(canForward({ body: 'q', poll: {} }), false);
});

test('ten photos at most, and only photos', () => {
  const f = (n, type = 'image/jpeg') => Array.from({ length: n }, () => ({ type }));
  assert.deepEqual([addPhotos(f(3), f(4)).files.length, addPhotos(f(3), f(4)).tooMany], [7, false]);
  assert.deepEqual([addPhotos(f(8), f(4)).files.length, addPhotos(f(8), f(4)).tooMany], [10, true]);
  assert.equal(addPhotos([], f(2, 'text/plain')).files.length, 0);
});

test('time in words, and from when it is counted', () => {
  assert.deepEqual([spent(30), spent(2700), spent(7500), spent(7200)], ['<1m', '45m', '2h 5m', '2h']);
  const today = new Date('2026-12-25T12:00:00');
  assert.equal(countedFrom('2026-12-23', today), '2026-12-23');
  assert.equal(countedFrom('2026-11-20', today), null);
});
