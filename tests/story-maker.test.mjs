import test from 'node:test';
import assert from 'node:assert/strict';
import { WIDTH, HEIGHT, centre, identity, stagePoint, photoSize, localPoint, snapped, transform,
  fingers, gesture, softColour, originalGif, storyCaption } from '../src/lib/storyMaker.js';

test('same stage coordinates on a phone or a computer, fit and cover', () => {
  assert.deepEqual([WIDTH, HEIGHT], [1080, 1920]);
  for (const width of [360, 390, 480]) {
    const rect = { left: 30, top: 50, width, height: width * 16 / 9 };
    assert.deepEqual(stagePoint(rect, 30 + width/2, 50 + rect.height/2), centre);
  }
  assert.deepEqual(photoSize(1600, 800), { width: 1080, height: 540 });
  assert.deepEqual(photoSize(1600, 800, true), { width: 3840, height: 1920 });
  assert.deepEqual(photoSize(400, 800), { width: 960, height: 1920 });
});

test('drag, snap, clamp and rotate around a moving pinch centre', () => {
  const one = fingers([{ x: 100, y: 50 }]);
  const moved = gesture(identity, one, { ...one, x: 107, y: 200 });
  assert.deepEqual([moved.x, moved.y], [540, 1110]);
  assert.deepEqual(snapped({ x: 560, y: 950 }), { x: 560, y: 960 });
  const start = fingers([{x: 400,y: 960},{x: 600,y: 960}]);
  const end = fingers([{x: 300,y: 300},{x: 300,y: 700}]);
  const turned = gesture(identity, start, end);
  assert.deepEqual([turned.x, turned.y, turned.angle, turned.scale], [300, 580, Math.PI/2, 2]);
  assert.deepEqual(localPoint({ ...turned, width: 100, height: 100 }, end), { x: 10, y: 50 });
  assert.equal(transform(identity, centre, centre, .01).scale, .3);
  assert.equal(transform(identity, centre, centre, 12).scale, 5);
});

test('transparent pixels do not colour the background', () => {
  assert.equal(softColour([0,0,0,0]), '#e5ddd7');
  assert.equal(softColour([255,0,0,255, 0,0,255,0]), '#ff5f5d');
});

test('caption keeps existing names and only adds complete mentions that fit', () => {
  assert.equal(storyCaption('Hey @Tuli', ['@tuli','@Mili','@Mili']), 'Hey @Tuli @Mili');
  assert.equal(storyCaption('Hi @Tuli-x.', ['@tuli-x']), 'Hi @Tuli-x.');
  assert.equal(storyCaption('a'.repeat(197), ['@mili','@a']), 'a'.repeat(197) + ' @a');
});

test('only untouched GIFs keep the original bytes', () => {
  const gif = { ...identity, file: { type: 'image/gif' }, tint: '#333' };
  assert.ok(originalGif(gif, [], '#333'));
  assert.ok(!originalGif(gif, [{}], '#333'));
  assert.ok(!originalGif({ ...gif, scale: .8 }, [], '#333'));
  assert.ok(!originalGif(gif, [], '#111'));
});
