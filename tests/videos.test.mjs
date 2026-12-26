import test from 'node:test';
import assert from 'node:assert/strict';
import { VIDEO_WORDS, fileSize, isPostVideo, videoBody, videoClock, videoEnded } from '../src/lib/videos.js';
import { canForward } from '../src/lib/forward.js';

test('a chat video without words of its own shows no words', () => {
  const video = { name: 'a/b/c.mp4', seconds: 9 };
  assert.equal(videoBody({ body: VIDEO_WORDS, video }), '');
  assert.equal(videoBody({ body: 'Look!', video }), 'Look!');
  assert.equal(videoBody({ body: VIDEO_WORDS }), VIDEO_WORDS);
});
test('length, last day and place', () => {
  assert.equal(videoClock(9), '0:09'); assert.equal(videoClock(60), '1:00');
  assert.equal(videoEnded({ until: '2026-12-01T00:00:00+00:00' }, Date.parse('2026-12-02')), true);
  assert.equal(videoEnded({ until: '2026-12-03T00:00:00+00:00' }, Date.parse('2026-12-02')), false);
  assert.equal(videoEnded({}), false);
  assert.equal(isPostVideo({ name: 'me/x.mp4' }), true); assert.equal(isPostVideo({ name: 'me/chat/x.mp4' }), false);
});
test('sizes', () => { assert.deepEqual([900, 4404019, 1395864371].map(fileSize), ['1 KB', '4.2 MB', '1.3 GB']); });
test('a video is not sent on into another chat', () => {
  const photo = { id: 1, body: '', image_url: 'chat-media/a/b/1.jpg' };
  assert.equal(canForward(photo), true); assert.equal(canForward({ ...photo, video: { name: 'a/b/c.mp4' } }), false);
});
