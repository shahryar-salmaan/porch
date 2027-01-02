// Songs on notes, posts and stories (212). The same examples as SongsTest.kt.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readSongs, songAddress, songOnly, songWords } from '../../src/lib/songs.js';

const song = { id: '123', title: 'Evening Ferry', artist: 'The Made Ups', cover: 'https://is1-ssl.mzstatic.com/a/300x300bb.jpg', clip: 'https://audio-ssl.itunes.apple.com/a.m4a', link: 'https://music.apple.com/us/album/a/1?i=123' };
const row = (id, title, artist = 'The Made Ups', clip = song.clip) => ({ trackId: id, trackName: title, artistName: artist, previewUrl: clip, artworkUrl100: 'https://is1-ssl.mzstatic.com/a/100x100bb.jpg', trackViewUrl: `https://music.apple.com/us/album/a/1?i=${id}` });

test("Apple's answer becomes songs", () => {
  const got = readSongs({ results: [row(123, 'Evening Ferry'), row(124, 'evening ferry', 'the made ups'), row(125, 'No Preview', undefined, ''), row(126, 'Rain')] });
  assert.deepEqual(got.map((s) => s.id), ['123', '126']);
  assert.deepEqual(got[0], song);
  assert.deepEqual(readSongs('sorry'), []);
  assert.ok(songAddress(' habib & co ').endsWith('&term=habib+%26+co'));
});

test('a song alone has words only for older apps', () => {
  assert.equal(songWords(song, 60), '🎵 Evening Ferry · The Made Ups');
  assert.ok(songOnly('🎵 Evening Ferry · The Made Ups', song));
  assert.ok(!songOnly('Listen to this', song) && !songOnly('🎵 Evening Ferry · The Made Ups', null) && !songOnly('', song));
  const long = { ...song, title: 'A'.repeat(90) };
  assert.equal([...songWords(long, 60)].length, 60);
  assert.ok(songOnly(songWords(long, 60), long));
});
