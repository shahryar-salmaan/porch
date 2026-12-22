import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { stripTypeScriptTypes } from 'node:module'

const src = stripTypeScriptTypes(readFileSync(new URL('../functions/link-preview/safety.ts', import.meta.url), 'utf8'))
const { cleanUrl, isPrivateAddress, parsePreview } = await import(`data:text/javascript,${encodeURIComponent(src)}`)

test('never private or internal addresses', () => {
  for (const ip of ['127.0.0.1', '10.1.2.3', '172.20.0.1', '192.168.1.1', '169.254.169.254', '100.64.0.1', '0.0.0.0', '::1', 'fd00::1', 'fe80::1', '::ffff:127.0.0.1'])
    assert.equal(isPrivateAddress(ip), true, ip)
  for (const ip of ['8.8.8.8', '104.16.1.1', '2606:4700::1111'])
    assert.equal(isPrivateAddress(ip), false, ip)
})

test('only plain web links', () => {
  assert.equal(cleanUrl('https://example.com/a#x'), 'https://example.com/a')
  for (const bad of ['ftp://example.com', 'https://user:pw@example.com', 'http://localhost/', 'http://127.0.0.1/',
    'http://169.254.169.254/latest', 'https://example.com:8080/', 'http://intranet/', 'javascript:alert(1)', 'http://[::1]/'])
    assert.equal(cleanUrl(bad), null, bad)
})

test('reads Open Graph tags, with fallbacks', () => {
  const html = `<html><head><title>Plain &amp; simple</title>
    <meta property="og:title" content="Big &quot;news&quot; today">
    <meta name="description" content="A short   summary">
    <meta property="og:image" content="/img/cover.jpg">
    <meta property="og:site_name" content="Daily Star"></head></html>`
  assert.deepEqual(parsePreview(html, 'https://www.example.com/story'), {
    ok: true, title: 'Big "news" today', description: 'A short summary',
    image: 'https://www.example.com/img/cover.jpg', site: 'Daily Star',
  })
  const bare = parsePreview('<title>Only a title</title>', 'https://www.example.org/')
  assert.equal(bare.title, 'Only a title'); assert.equal(bare.site, 'example.org'); assert.equal(bare.image, null)
  assert.equal(parsePreview('<p>nothing</p>', 'https://x.example/').ok, false)
  assert.equal(parsePreview('<meta property="og:title" content="t"><meta property="og:image" content="http://127.0.0.1/x.png">', 'https://x.example/').image, null)
})
