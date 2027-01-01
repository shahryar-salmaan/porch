import test from 'node:test';
import assert from 'node:assert/strict';
import { knowNames, mentionName, namesFrom, plainNames } from '../src/lib/mentionNames.js';

const wait = () => new Promise((r) => setTimeout(r, 100));

test('names are asked for together, once', async () => {
  const asked = [];
  namesFrom(async (list) => { asked.push(list); return [{ username: 'nadia', display_name: 'Nadia Rahman' }]; });
  assert.equal(mentionName('Nadia'), null);
  assert.equal(mentionName('nobody.here'), null);
  await wait();
  assert.equal(mentionName('nadia'), 'Nadia Rahman');
  assert.equal(mentionName('nobody.here'), null);
  await wait();
  assert.deepEqual(asked, [['nadia', 'nobody.here']]);
});

test('people already on the screen are not asked for', async () => {
  let n = 0;
  namesFrom(async () => { n += 1; return []; });
  knowNames([{ username: 'rafi', display_name: 'Rafi' }]);
  assert.equal(plainNames('hi @rafi, see @everyone at a@rafi.com'), 'hi Rafi, see @everyone at a@rafi.com');
  assert.equal(plainNames('hi @rafi', true), 'hi @Rafi');   // in chats
  await wait();
  assert.equal(n, 0);
});

test('after no answer it is asked again', async () => {
  namesFrom(async () => { throw new Error('offline'); });
  mentionName('later');
  await wait();
  namesFrom(async () => [{ username: 'later', display_name: 'Later' }]);
  mentionName('later');
  await wait();
  assert.equal(mentionName('later'), 'Later');
});
