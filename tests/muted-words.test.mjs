import { test } from 'node:test';
import assert from 'node:assert/strict';

// mutedWords.js imports the Supabase client; test the pure parts by loading them on their own.
const src = (await import('node:fs')).readFileSync(new URL('../src/lib/mutedWords.js', import.meta.url), 'utf8');
const pure = src.split('// One copy of the list')[0].replace(/^import .*$/gm, '');
const { mutedMatch, cleanMutedWord } = await import(`data:text/javascript,${encodeURIComponent(pure)}`);

test('whole words only, any case', () => {
  assert.equal(mutedMatch('What a PARTY', ['art']), null);
  assert.equal(mutedMatch('Modern Art today', ['art']), 'art');
  assert.equal(mutedMatch('no spoilers', ['spoiler']), null);
});

test('hashtags, phrases and Bangla', () => {
  assert.equal(mutedMatch('Big news #Election', ['election']), 'election');
  assert.equal(mutedMatch('the  final   score was', ['final score']), 'final score');
  assert.equal(mutedMatch('আজ খেলা আছে', ['খেলা']), 'খেলা');
  assert.equal(mutedMatch('খেলাধুলা', ['খেলা']), null);
});

test('typed words are tidied', () => {
  assert.equal(cleanMutedWord('  #Final   Score '), 'final score');
});
