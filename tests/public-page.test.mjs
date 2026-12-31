import test from 'node:test';
import assert from 'node:assert/strict';
import { atName, fillPage } from '../src/lib/publicPage.js';
import { porchLabel, porchPlace, sharedProfileName } from '../src/lib/porchLinks.js';

test('porch.bd/@name', () => {
  assert.equal(atName('/@Nadia'), 'nadia');
  assert.equal(atName('/@lumi_bot/'), 'lumi_bot');
  for (const p of ['/', '/nadia', '/@', '/@a', '/@nadia/x', '/@na dia', '/@<b>x', '/get/']) assert.equal(atName(p), null, p);
});

test('a link to a public page counts as a link to the profile, as in the app', () => {
  assert.equal(porchPlace('https://porch.bd/@Nadia'), '#/u/nadia');
  assert.equal(sharedProfileName('https://porch.bd/@nadia'), 'nadia');
  assert.equal(porchLabel('https://www.porch.bd/@nadia'), '@nadia');
  assert.equal(sharedProfileName('https://example.com/@nadia'), null);
  assert.equal(porchPlace('https://porch.bd/get/'), null);
});

const html = '<html><head><title>Porch</title><meta name="description" content="x" /><meta property="og:title" content="Porch" /></head><body></body></html>';
const at = { site: 'https://porch.bd', photos: 'https://p.example', supabase: 'https://a.co' };

test('the card shows the person, and what they wrote stays words', () => {
  const out = fillPage(html, 'nadia', { profile: { username: 'nadia', display_name: 'N"<b>', bio: '</script><script>alert(1)$&', avatar_url: 'https://a.co/storage/v1/object/public/photos/x/a.jpg' }, posts: [] }, at);
  assert.equal(out.match(/<title>/g).length, 1);
  assert.equal(out.match(/og:title/g).length, 1);
  assert.equal(out.match(/<\/script>/g).length, 1);
  assert.ok(out.includes('content="https://p.example/photos/x/a.jpg"'));
  assert.equal(JSON.parse(out.match(/id="porch-page">(.*?)<\/script>/)[1]).page.profile.bio, '</script><script>alert(1)$&');
});

test('no page: nothing about the name', () => {
  const out = fillPage(html, 'nadia', null, at);
  assert.ok(out.includes('<title>Porch</title>') && out.includes('noindex') && out.includes('"page":null'));
});

test('posts stand in two columns that end at about the same height, newest on top', async () => {
  const { inColumns } = await import('../src/lib/publicPage.js');
  const say = (id, body) => ({ id, body, image_url: null }), pic = (id) => ({ id, body: '', image_url: 'x' });
  const ids = (posts) => inColumns(posts).map((c) => c.map((p) => p.id));
  assert.deepEqual(ids([]), []);
  assert.deepEqual(ids([pic(1)]), [[1]]);
  assert.deepEqual(ids([say(1, 'Tea.'), pic(2), say(3, 'Good day!')]), [[1, 3], [2]]);
  assert.deepEqual(ids([pic(1), say(2, 'Hi'), say(3, 'Hello'), pic(4)]), [[1, 4], [2, 3]]);
});
