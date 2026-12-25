// Prayer times everywhere. The Android app has the same examples (WorldPrayerTest.kt).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { NONE, hanafi, methodOf, moments, parseMine, timesOf, wallClock } from '../src/lib/apps/prayer.js';
import { biggestIn, parseCities, searchCities } from '../src/lib/apps/cities.js';

const file = readFileSync(new URL('../src/lib/apps/cities.txt', import.meta.url), 'utf8');
const all = parseCities(file);
const land = (code) => all.find((c) => c.code === code);

test('the app and the website have the same city list', () => {
  assert.equal(file, readFileSync(new URL('../android/app/src/main/assets/cities.tsv', import.meta.url), 'utf8'));
});

test('as the countries publish (api.aladhan.com, earlier Asr)', () => {
  for (const [code, day, line] of [
    ['MA', '2026-12-25', '34.0209 -6.8416 05:56 07:31 12:32 15:06 17:29 18:49'], ['MA', '2026-06-21', '34.0209 -6.8416 04:25 06:16 13:34 17:14 20:47 22:20'],
    ['DZ', '2026-12-25', '36.7538 3.0588 06:25 07:58 12:48 15:19 17:37 19:05'], ['DZ', '2026-06-21', '36.7538 3.0588 03:37 05:29 12:50 16:41 20:10 21:54'],
    ['TN', '2026-12-25', '36.8065 10.1815 05:57 07:30 12:19 14:51 17:09 18:42'], ['TR', '2026-06-21', '41.0082 28.9784 03:24 05:25 13:11 17:11 20:47 22:38'],
    ['AE', '2026-12-25', '25.2048 55.2708 05:39 07:02 12:22 15:16 17:39 18:59'], ['JO', '2026-06-21', '31.95 35.93 03:51 05:31 12:38 16:18 19:50 21:26'],
    ['MY', '2026-12-25', '3.139 101.687 05:51 07:15 13:13 16:37 19:11 20:26'],
  ]) {
    const [lat, lng, ...want] = line.split(' ');
    timesOf(day, { lat: +lat, lng: +lng, zone: land(code).places[0].city.zone, country: code }, true).forEach((m, i) => {
      const [h, min] = want[i].split(':').map(Number);
      assert.ok(Math.abs(m - h * 60 - min) <= 2, `${code} ${day} ${i}: ${wallClock(m)}, published ${want[i]}`);
    });
  }
});

test('every country has times in order', () => {
  for (const c of all) for (const { city } of c.places.slice(0, 5)) for (const d of ['2026-06-21', '2026-12-21']) {
    const t = moments(d, city, !hanafi(c.code));
    assert.ok(t.every((x, i) => i === 0 || x > t[i - 1]) && t[5] < t[0] + 1440, `${city.name} ${d} ${t.map(wallClock)}`);
  }
});

test('Makkah: Isha two hours after Maghrib in Ramadan', () => {
  const c = land('SA').places.find((p) => p.city.name === 'Makkah').city;
  const gap = (d) => { const t = moments(d, c, true, methodOf('SA')); return t[5] - t[4]; };
  assert.equal(gap('2026-12-25'), 90); assert.equal(gap('2027-02-20'), 120);
});

test('finds cities and countries, in other languages too', () => {
  const first = (q) => { const [f] = searchCities(all, q); return `${f.city.name}, ${f.country}`; };
  assert.equal(first('casa'), 'Casablanca, Morocco'); assert.equal(first('Alger'), 'Algiers, Algeria'); assert.equal(first('maroc'), 'Casablanca, Morocco');
  assert.equal(first('الدار البيضاء'), 'Casablanca, Morocco'); assert.equal(first('paris'), 'Paris, France'); assert.equal(first('dhaka'), 'Dhaka, Bangladesh');
  assert.ok(searchCities(all, 'morocco').every((f) => f.country === 'Morocco')); assert.deepEqual(searchCities(all, 'zzqq'), []);
  assert.equal(biggestIn(all, 'Africa/Casablanca').name, 'Casablanca'); assert.equal(biggestIn(all, 'Africa/Algiers').name, 'Algiers'); assert.equal(biggestIn(all, 'Asia/Dhaka').name, 'Dhaka');
});

test('your own minutes, only for the prayer you changed', () => {
  const c = land('MA').places.find((p) => p.city.name === 'Rabat').city, m = methodOf('SA');
  const plain = moments('2026-12-25', c, true, m), mine = moments('2026-12-25', c, true, { ...m, mine: parseMine('-2,0,0,5,3,0') });
  assert.deepEqual(mine.map((x, i) => x - plain[i]), [-2, 0, 0, 5, 3, 0]);
  assert.deepEqual(parseMine('99,0,x,0,0,-99'), [30, 0, 0, 0, 0, -30]); assert.deepEqual(parseMine('1,2'), NONE); assert.deepEqual(parseMine(null), NONE);
});
