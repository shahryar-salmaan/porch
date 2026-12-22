import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fetchAllRows } from '../src/lib/dataExport.js';

// A pretend query: 2500 rows, served in pages like the database does.
function fakeTable(n) {
  const rows = Array.from({ length: n }, (_, i) => ({ id: i + 1 }));
  return () => ({ range: async (a, b) => ({ data: rows.slice(a, b + 1), error: null }) });
}

test('reads every page, not just the first 1000 rows', async () => {
  assert.equal((await fetchAllRows(fakeTable(2500))).length, 2500);
  assert.equal((await fetchAllRows(fakeTable(1000))).length, 1000);
  assert.equal((await fetchAllRows(fakeTable(0))).length, 0);
});

test('an error stops it instead of saving half the data', async () => {
  const broken = () => ({ range: async () => ({ data: null, error: { message: 'boom' } }) });
  await assert.rejects(fetchAllRows(broken));
});
