import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { POWER_GROUPS, turnPower } from '../src/lib/staffPowers.js';

// The same examples as in OwnerShots.kt.
test('powers that need each other', () => {
  const f = (on, key, yes) => [...turnPower(new Set(on), key, yes)].sort();
  assert.deepEqual(f([], 'users.suspend', true), ['users.suspend', 'users.view']);
  assert.deepEqual(f(['users.view', 'users.ban', 'users.email', 'appeals.handle'], 'users.view', false), ['appeals.handle']);
  assert.deepEqual(f(['reports.view', 'messages.remove'], 'messages.remove', false), ['reports.view']);
  assert.deepEqual(f([], 'appeals.handle', true), ['appeals.handle']);
});

test('both apps and the database have the same powers, and each has its words', () => {
  const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), 'utf8');
  const web = POWER_GROUPS.flatMap(([, , keys]) => keys);
  const kotlin = read('android/app/src/main/java/com/porch/app/ui/settings/StaffPowers.kt');
  assert.deepEqual([...kotlin.matchAll(/Pick\("([a-z.]+)"/g)].map((m) => m[1]), web);
  const sql = read('supabase/migrations/194_finer_powers.sql').match(/powers_to_give\(\)[\s\S]*?array\[([\s\S]*?)\]/)[1];
  assert.deepEqual([...sql.matchAll(/'([a-z.]+)'/g)].map((m) => m[1]).sort(), web.filter((k) => k !== 'roles.manage').sort());
  const words = read('src/lib/i18n.jsx');
  for (const k of web) assert.ok(words.includes(`'power_${k}':`), k);
});

test('both apps give the same job titles', () => {
  const read = (p) => readFileSync(new URL(`../${p}`, import.meta.url), 'utf8');
  const words = read('src/lib/i18n.jsx');
  const roles = [...read('android/app/src/main/java/com/porch/app/ui/settings/StaffRoles.kt').matchAll(/Pick\("([a-z]+)", "([^"]+)"/g)];
  assert.equal(roles.length, 9);
  for (const [, key, title] of roles) assert.ok(words.includes(`job_${key}: '${title}'`), key);
});
