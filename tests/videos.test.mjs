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

// The same examples are in VideosTest.kt (AutoPlay).
test('videos that play by themselves: when', async () => {
  const { mayAutoPlay, onMobileData } = await import('../src/lib/autoPlay.js');
  assert.equal(mayAutoPlay('wifi', false, false), true); assert.equal(mayAutoPlay('wifi', true, false), false);
  assert.equal(mayAutoPlay('always', true, false), true); assert.equal(mayAutoPlay('always', true, true), false);
  assert.equal(mayAutoPlay('always', false, true), true); assert.equal(mayAutoPlay('never', false, false), false);
  assert.equal(onMobileData({ type: 'cellular' }, true), true); assert.equal(onMobileData({ type: 'wifi' }, true), false);
  assert.equal(onMobileData({ type: 'wifi', saveData: true }, true), true);
  assert.equal(onMobileData(undefined, true), true); assert.equal(onMobileData({}, false), false);
});
test('videos that play by themselves: which', async () => {
  const { pickVideo } = await import('../src/lib/autoPlay.js');
  const pick = (o) => pickVideo(Object.entries(o).map(([k, [top, bottom, tall]]) => [k, { top, bottom, tall }]), 1000);
  assert.equal(pick({ a: [100, 500, 400], b: [600, 1000, 600] }), 'a');   // nearer the middle
  assert.equal(pick({ a: [0, 100, 400], b: [700, 1000, 400] }), 'b');     // only a bit of the first is left
  assert.equal(pick({ a: [0, 200, 400] }), null);
  assert.equal(pick({ a: [0, 700, 2000] }), 'a');                         // very tall: it fills most of the screen
  assert.equal(pick({ a: [0, 0, 400] }), null); assert.equal(pick({}), null);
});
