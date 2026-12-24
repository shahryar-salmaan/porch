import test from 'node:test';
import assert from 'node:assert/strict';
import { initialsOf } from '../src/lib/initials.js';

// the same examples as NamesTest.kt
test('letters for a name with no picture', () => {
  for (const [name, letters] of [["Nadia 🔥 Rahman", "NR"], ["🌸 Riya", "R"], ["আরিফ হোসেন", "আহ"], ["🔥", "🔥"], ["  ", "?"], ["𝓝ora", "𝓝"]]) assert.equal(initialsOf(name), letters);
});
