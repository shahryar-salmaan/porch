// Turns assets/stickers/svg/*.svg into 512x512 see-through WebP for the website and the Android app.
// Run: node assets/stickers/render.mjs <path to the Fredoka 700 .woff2 file>
import { createRequire } from 'node:module';
import fs from 'node:fs';
import path from 'node:path';
const { chromium } = createRequire(import.meta.url)('playwright');
const dir = path.dirname(new URL(import.meta.url).pathname);
const root = path.join(dir, '../..');
const outs = ['public/stickers', 'android/app/src/main/assets/stickers'].map((d) => path.join(root, d));
const font = fs.readFileSync(process.argv[2]).toString('base64');
const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 512, height: 512 } });
const names = fs.readdirSync(path.join(dir, 'svg')).filter((f) => f.endsWith('.svg'));
await page.setContent(`<style>@font-face{font-family:Fredoka;font-weight:700;src:url(data:font/woff2;base64,${font})}body{margin:0;background:transparent}</style><b style="font-family:Fredoka">x</b><div id="s"></div>`);
await page.evaluate(() => document.fonts.load('700 40px Fredoka'));
await page.evaluate(() => document.querySelector('b').remove());
for (const f of names) {
  await page.evaluate((x) => { document.getElementById('s').innerHTML = x; }, fs.readFileSync(path.join(dir, 'svg', f), 'utf8'));
  const png = (await page.locator('svg').screenshot({ omitBackground: true })).toString('base64');
  const webp = await page.evaluate(async (b64) => {
    const img = new Image(); img.src = `data:image/png;base64,${b64}`; await img.decode();
    const c = document.createElement('canvas'); c.width = c.height = 512; c.getContext('2d').drawImage(img, 0, 0, 512, 512);
    return c.toDataURL('image/webp', 0.88).split(',')[1];
  }, png);
  for (const o of outs) fs.writeFileSync(path.join(o, f.replace('.svg', '.webp')), Buffer.from(webp, 'base64'));
}
await browser.close();
console.log(names.length, 'stickers rendered');
