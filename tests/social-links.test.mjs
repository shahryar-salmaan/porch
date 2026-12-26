import test from 'node:test';
import assert from 'node:assert/strict';
import { linkHandle, linkLabels } from '../src/lib/socialLinks.js';

// The Android app has the same examples in SocialLinksTest.kt.
test('names on other sites', () => {
  for (const [url, name] of [
    ['https://www.instagram.com/ann.b/?igsh=x1', '@ann.b'],
    ['https://www.tiktok.com/@ann', '@ann'],
    ['https://facebook.com/share/1HS9r/', null],
    ['https://facebook.com/ann.b', '@ann.b'],
    ['https://facebook.com/profile.php?id=5', null],
    ['https://youtube.com/@ann', '@ann'],
    ['https://youtube.com/watch?v=1', null],
    ['https://www.instagram.com/p/Abc/', null],
    ['https://snapchat.com/add/ann', '@ann'],
    ['https://linkedin.com/in/ann-b/', '@ann-b'],
    ['https://ann.com/me', null],
  ]) assert.equal(linkHandle(url), name, url);
});
test('what each link is called', () => {
  assert.deepEqual(linkLabels(['https://instagram.com/ann', 'https://instagram.com/ann/', 'https://instagram.com/ann_b', 'https://facebook.com/share/1/', 'https://facebook.com/share/2/', 'https://ann.com/me']).map((l) => l.label),
    ['@ann', '@ann_b', 'Facebook', 'Facebook 2', 'ann.com']);
});
