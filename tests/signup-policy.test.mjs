import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { policy } from '../supabase/functions/signup-policy/policy.mjs';
import { branding } from '../supabase/functions/signup-policy/mail.mjs';

function server(initial = {}) {
  const config = { mailer_autoconfirm: true, smtp_pass: 'do-not-return', ...initial };
  const writes = [];
  return { writes, request: async patch => {
    if (!patch) return { ...config };
    writes.push(patch);
    Object.assign(config, patch);
  } };
}
const owner = () => true;
test('denied and invalid actions cannot contact Management API', async () => {
  let calls = 0;
  for (const a of ['skip','require','read','brand'])
    await assert.rejects(policy(a, () => false, () => calls++), /denied/);
  await assert.rejects(policy({ mailer_autoconfirm: true }, owner, () => calls++), /bad_request/);
  assert.equal(calls, 0);
});
test('only public status is returned, branding does not turn on confirmation', async () => {
  const {request, writes} = server();
  assert.deepEqual(await policy('read',owner,request), { required:false, branded:false });
  await assert.rejects(policy('require',owner,request), /brand_first/);
  assert.deepEqual(await policy('brand',owner,request), { required:false, branded:true });
  assert.deepEqual(writes, [branding]);
  assert.equal(Object.keys(branding).length, 4);
});
test('settings change only autoconfirm and use the value read back', async () => {
  const {request, writes} = server(branding);
  assert.equal((await policy('require',owner,request)).required, true);
  assert.equal((await policy('skip',owner,request)).required, false);
  assert.deepEqual(writes,[{mailer_autoconfirm:false},{mailer_autoconfirm:true}]);
  await assert.rejects(policy('require',owner,async () => ({...branding, mailer_autoconfirm:true})), /unavailable/);
});
test('missing status is never shown as off, disabling works with legacy templates',async () => {
  await assert.rejects(policy('read',owner,async () => ({})),/unavailable/);
  assert.deepEqual(await policy('skip',owner,server({mailer_autoconfirm:false}).request), {required:false, branded:false});
});
test('templates include branding and a compatible link, with a code for signup only', () => {
  for (const k of ['confirmation','recovery']) {
    const html = branding['mailer_templates_'+k+'_content'];
    assert.ok(html.includes('https://porch.bd/icon-192.png'));
    assert.ok(html.includes('href="{{ .ConfirmationURL }}"'));
    assert.equal(html.includes('{{ .Token }}'), k === 'confirmation');
  }
});
test('Google uses basic identity only and terms agree with both clients', () => {
  const read = path => readFileSync(new URL('../'+path,import.meta.url),'utf8');
  const android = 'android/app/src/main/java/com/porch/app/';
  const web = read('src/components/Auth.jsx'), phone = read(android+'ui/auth/AuthScreen.kt');
  assert.match(web,/scopes: 'openid email profile'/);
  assert.match(phone,/GetSignInWithGoogleOption\.Builder\(clientId\)\.setNonce\(nonce\)/);
  assert.doesNotMatch(web + phone, /birthdays?\.read|age_range|ageRange|people\.googleapis\.com/i);
  const version = read('src/config.js').match(/TERMS_VERSION = '([^']+)'/)[1];
  assert.ok(read(android+'data/Repo.kt').includes('TERMS_VERSION = "'+version+'"'));
  assert.ok(read('supabase/migrations/170_google_onboarding.sql').includes("p_terms_version is distinct from '"+version+"'"));
});
