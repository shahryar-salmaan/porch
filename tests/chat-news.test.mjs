import test from 'node:test';
import assert from 'node:assert/strict';
import { joinNews, leavesHole } from '../src/lib/chatNews.js';

const m = (a, b) => Array.from({ length: b - a + 1 }, (_, i) => ({ id: a + i }));
const ids = (list) => list.map((x) => x.id);

// The Android app has the same examples in ChatHistoryRefreshTest.kt.
test('after a long absence the newest show, and nothing is missing in between', () => {
  const evening = m(1, 80);
  assert.deepEqual(ids(joinNews(evening, m(401, 500), 100, 80)), ids(m(401, 500)));
  assert.deepEqual(ids(joinNews(evening, m(81, 130), 100, 80)), ids(m(1, 130)));
  assert.equal(joinNews(evening, m(61, 100), 40, 80).length, 100);
  assert.equal(joinNews([{ id: -5 }, ...evening], m(401, 500), 100, 80)[0].id, -5);
  assert.equal(leavesHole([], 100, 80), false);
});
