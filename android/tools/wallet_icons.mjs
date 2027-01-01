// The Wallet's category icons, one list for both apps: node android/tools/wallet_icons.mjs
// What is saved is still the emoji (older apps show it); the apps draw the icon standing beside it here.
// Line icons are from Lucide (lucide.dev, ISC licence), the set Porch uses everywhere; the auto-rickshaw and the mosque are Porch's own.
import { readFileSync, writeFileSync } from 'node:fs';

const OWN = {
  rickshaw: ['M5 17.2H4a1 1 0 0 1-1-1V8.6a3.4 3.4 0 0 1 3.4-3.4H13a2.4 2.4 0 0 1 2.2 1.4l2.5 5.6', 'M3 11.4h5.4', 'M8.4 5.2v12', 'M9 17.2h6.4', 'M15.4 17.2l-1.2-3.4h2.2l1.3-1.6 2.1.8a1.9 1.9 0 0 1 1.2 1.8v1', 'M5 17.4a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z', 'M16.2 17.4a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z'],
  mosque: ['M6.5 21v-6.2c0-3.4 3.2-4.6 5.5-7 2.3 2.4 5.5 3.6 5.5 7V21', 'M12 7.8V4.5', 'M10 21v-3a2 2 0 0 1 4 0v3', 'M2.5 21h19', 'M3 21V11', 'M21 21V11'],
};
// emoji, icon; the ones people can choose stand in this order, the built-in categories first
const LIST = `🍛 utensils|🛺 rickshaw|💡 lightbulb|📶 wifi|🛍️ shopping-bag|🏠 house|💊 pill|📚 book-open|👨‍👩‍👧 users-round|🎉 party-popper|🎁 gift|🤲 hand-heart|🛒 shopping-cart|☕ coffee|🧾 receipt-text|📦 package
💼 briefcase|🏪 store|💻 laptop|📖 presentation|🏷️ tag|🍔 hamburger|🍎 apple|🐟 fish|🥩 beef|🌾 wheat|🚌 bus|🚗 car|🏍️ motorbike|🚲 bike|⛽ fuel|✈️ plane|🏥 hospital|🩺 stethoscope|👕 shirt|💍 gem|✨ sparkles|💇 scissors
📱 smartphone|📺 tv|🎮 gamepad-2|🎬 clapperboard|🎵 music|📷 camera|🏋️ dumbbell|🍼 baby|🐾 paw-print|🌱 sprout|🕌 mosque|🎓 graduation-cap|🔧 wrench|🧺 washing-machine|💧 droplet|🔥 flame|🪑 armchair|🛡️ shield|📈 trending-up|💰 coins|❤️ heart|🎂 cake`;
// used by the Wallet itself: a card, a goal, lent, borrowed, finished
const OTHERS = '💳 credit-card|🎯 target|🤝 handshake|🫴 hand-coins|✅ check';

const n = (v) => String(Math.round(Number(v) * 1000) / 1000);
function pathOf([tag, a]) {
  const arc = (cx, cy, rx, ry) => `M${n(cx - rx)} ${n(cy)}a${n(rx)} ${n(ry)} 0 1 0 ${n(rx * 2)} 0a${n(rx)} ${n(ry)} 0 1 0 ${n(-rx * 2)} 0Z`;
  const v = Object.fromEntries(Object.entries(a).map(([k, x]) => [k, Number(x)]));
  if (tag === 'path') return a.d;
  if (tag === 'circle') return arc(v.cx, v.cy, v.r, v.r);
  if (tag === 'ellipse') return arc(v.cx, v.cy, v.rx, v.ry);
  if (tag === 'line') return `M${n(v.x1)} ${n(v.y1)}L${n(v.x2)} ${n(v.y2)}`;
  if (tag === 'polyline' || tag === 'polygon') return `M${a.points.trim()}${tag === 'polygon' ? 'Z' : ''}`;
  if (tag === 'rect') {
    const r = v.rx || v.ry || 0, c = (x, y) => (r ? `a${n(r)} ${n(r)} 0 0 1 ${n(x)} ${n(y)}` : '');
    return `M${n(v.x + r)} ${n(v.y)}h${n(v.width - 2 * r)}${c(r, r)}v${n(v.height - 2 * r)}${c(-r, r)}h${n(2 * r - v.width)}${c(-r, -r)}v${n(2 * r - v.height)}${c(r, -r)}Z`;
  }
  throw new Error(`can't draw ${tag}`);
}
const read = (text) => Promise.all(text.split(/[|\n]/).map(async (x) => {
  const [emoji, name] = x.trim().split(' ');
  if (OWN[name]) return [emoji, OWN[name]];
  const dir = new URL('../../node_modules/lucide-react/dist/esm/icons/', import.meta.url);
  // a renamed icon's file only points to its new name
  const renamed = readFileSync(new URL(`${name}.mjs`, dir), 'utf8').match(/export \{ default \} from '\.\/([\w-]+)\.mjs'/)?.[1];
  const { __iconData } = await import(new URL(`${renamed || name}.mjs`, dir));
  return [emoji, __iconData.node.map(pathOf)];
}));
const list = await read(LIST), all = [...list, ...(await read(OTHERS))];
const plain = (e) => e.replaceAll('\uFE0F', '');
if (new Set(all.map(([e]) => plain(e))).size !== all.length) throw new Error('an emoji stands here twice');

const note = 'Made by android/tools/wallet_icons.mjs: change that file, not this one. Icons from Lucide (ISC licence) and Porch\'s own.';
writeFileSync('src/lib/apps/walletIcons.js', `// ${note}\nexport const WALLET_ICONS = {\n${all.map(([e, p]) => `  '${plain(e)}': ${JSON.stringify(p)},`).join('\n')}\n};\n/** The ones to choose from. */\nexport const WALLET_PICKS = ${JSON.stringify(list.map(([e]) => e))};\n`);
writeFileSync('android/app/src/main/java/com/porch/app/ui/apps/WalletIconArt.kt', `package com.porch.app.ui.apps\n\n// ${note}\ninternal val walletIconArt: Map<String, List<String>> by lazy { mapOf(\n${all.map(([e, p]) => `    "${plain(e)}" to listOf(${p.map((d) => JSON.stringify(d)).join(', ')}),`).join('\n')}\n) }\n\n/** The ones to choose from. */\ninternal val walletIconPicks = listOf(${list.map(([e]) => `"${e}"`).join(', ')})\n`);
console.log(`${all.length} icons`);
