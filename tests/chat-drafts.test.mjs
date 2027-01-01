import test from 'node:test';
import assert from 'node:assert/strict';

const kept = new Map();
globalThis.localStorage = new Proxy({ getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => { kept.set(k, v); }, removeItem: (k) => { kept.delete(k); } }, { ownKeys: () => [...kept.keys()], getOwnPropertyDescriptor: () => ({ enumerable: true, configurable: true }) });
const { draftOf, draftLine, keepDraft, forgetDrafts } = await import('../src/lib/drafts.js');
const { storyOver } = await import('../src/lib/storyRefs.js');

test('a draft belongs to one profile and one chat, and goes when it is empty or you sign out', () => {
  keepDraft('me', 'a', '  First line\nsecond'); keepDraft('me', 'b', 'Hi'); kept.set('porch.other', 'stays');
  assert.equal(draftOf('me', 'a'), '  First line\nsecond'); assert.equal(draftLine('me', 'a'), 'First line');
  assert.equal(draftOf('page', 'a'), ''); assert.equal(draftOf('me', 'c'), '');
  keepDraft('me', 'b', '  '); assert.equal(draftOf('me', 'b'), '');
  forgetDrafts(); assert.deepEqual([...kept.keys()], ['porch.other']);
});

// The same examples as in the Android app's StoryOverTest.
test('a story that is over is one line', () => {
  const now = Date.parse('2026-12-31T12:00:00Z'), old = '2026-12-30T11:00:00+00:00', fresh = '2026-12-31T11:00:00+00:00';
  assert.equal(storyOver({ text: 'Story' }, old, now), '');
  assert.equal(storyOver({ text: ' Eid Mubarak ' }, old, now), 'Eid Mubarak');
  assert.equal(storyOver({ text: 'Eid Mubarak' }, fresh, now), null);
  assert.equal(storyOver({ image_url: 'x.jpg', text: '' }, old, now), null);
  assert.equal(storyOver(null, old, now), null);
});
