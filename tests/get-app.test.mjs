import test from 'node:test';
import assert from 'node:assert/strict';
import { appAskHidden, chromeLink, hideAppAsk, insideAnotherApp, isAndroid, isIPhone } from '../src/lib/getApp.js';

const chrome = 'Mozilla/5.0 (Linux; Android 14; SM-A146P) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36';
test('browsers inside other apps are recognised, normal ones are not', () => {
  assert.ok(insideAnotherApp(`${chrome.replace('SM-A146P', 'SM-A146P; wv')} [FB_IAB/Orca-Android;FBAV/480.0.0.0;]`));
  assert.ok(insideAnotherApp('Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148 Instagram 300.0'));
  for (const ua of [chrome, `${chrome} SamsungBrowser/27.0`, `${chrome} EdgA/131.0`, 'Mozilla/5.0 (Android 14; Mobile; rv:133.0) Gecko/133.0 Firefox/133.0']) assert.ok(!insideAnotherApp(ua), ua);
  assert.ok(isAndroid(chrome)); assert.ok(!isIPhone(chrome));
});
test('the Chrome link keeps the address and has a way back', () => {
  const l = chromeLink('https://porch.example/get/');
  assert.ok(l.startsWith('intent://porch.example/get/#Intent;scheme=https;package=com.android.chrome;'));
  assert.ok(l.includes(encodeURIComponent('https://porch.example/get/'))); assert.ok(l.endsWith(';end'));
});
test('put away for three days, or for good', () => {
  const m = {}, store = { getItem: (k) => m[k] ?? null, setItem: (k, v) => { m[k] = v; } };
  assert.ok(!appAskHidden(0, store));
  hideAppAsk(false, 0, store); assert.ok(appAskHidden(2 * 86400000, store)); assert.ok(!appAskHidden(4 * 86400000, store));
  hideAppAsk(true, 0, store); assert.ok(appAskHidden(1000 * 86400000, store));
});
