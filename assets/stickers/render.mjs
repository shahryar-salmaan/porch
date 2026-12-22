// Renders assets/stickers/svg/*.svg to 512x512 PNGs with see-through backgrounds (then make WebP with PIL).
import { createRequire } from 'node:module';
const { chromium } = createRequire(import.meta.url)('playwright');
import fs from 'node:fs'; import path from 'node:path';
const dir = path.dirname(new URL(import.meta.url).pathname);
const out = path.join(dir, 'png'); fs.mkdirSync(out, { recursive: true });
const browser = await chromium.launch(); const page = await browser.newPage({ viewport: { width: 512, height: 512 } });
for (const f of fs.readdirSync(path.join(dir, 'svg')).filter((f) => f.endsWith('.svg'))) {
  const svg = fs.readFileSync(path.join(dir, 'svg', f), 'utf8');
  await page.setContent(`<html><body style="margin:0;background:transparent">${svg}</body></html>`);
  await page.locator('svg').screenshot({ path: path.join(out, f.replace('.svg', '.png')), omitBackground: true });
}
await browser.close();
