// Puts what people need for making bots on the website (called by vite.config.js after each build):
//   /bot.json           where the server is; the bot kit asks this when it starts, so bots go on working after a move
//   /bots/index.html    the guide (bot-kit/README.md) as a page, /bots/api.html the Porch Bot API (bot-kit/API.md)
//   /bots/ai.html       making a bot with AI, without coding (bot-kit/AI.md); /bots/for-ai.txt everything in one file for an AI
//   /bots/guide.md, /bots/ai.md, /bots/api.md   the same as files, /bots/porch-bot.zip the kit itself
// Never link the code repository here: the guide is for people who only use Porch.
import fs from 'node:fs';
import path from 'node:path';
import { deflateRawSync } from 'node:zlib';

const LEFT_OUT = new Set(['config.json', 'data.json', 'node_modules']);
const filesIn = (dir, at = '') => fs.readdirSync(path.join(dir, at), { withFileTypes: true }).filter((f) => !LEFT_OUT.has(f.name)).sort((a, b) => (a.name < b.name ? -1 : 1))
  .flatMap((f) => (f.isDirectory() ? filesIn(dir, `${at}${f.name}/`) : [`${at}${f.name}`]));

const TABLE = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k += 1) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
export const crc = (b) => { let c = 0xffffffff; for (const x of b) c = TABLE[(c ^ x) & 255] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0; };

/** A zip file made of [{ name, bytes }]. */
export function zip(files) {
  const parts = []; const index = []; let at = 0;
  for (const { name, bytes } of files) {
    const n = Buffer.from(name); const small = deflateRawSync(bytes);
    const about = Buffer.alloc(26);   // the same in both places: version, flags (names in UTF-8), way of packing, time, sizes
    about.writeUInt16LE(20, 0); about.writeUInt16LE(0x800, 2); about.writeUInt16LE(8, 4); about.writeUInt16LE(0, 6); about.writeUInt16LE(0x5c21, 8);
    about.writeUInt32LE(crc(bytes), 10); about.writeUInt32LE(small.length, 14); about.writeUInt32LE(bytes.length, 18); about.writeUInt16LE(n.length, 22);
    const end = Buffer.alloc(14); end.writeUInt32LE(0o100644 * 65536, 6); end.writeUInt32LE(at, 10);
    index.push(Buffer.from([0x50, 0x4b, 1, 2, 20, 3]), about, end, n);
    parts.push(Buffer.from([0x50, 0x4b, 3, 4]), about, n, small);
    at += 30 + n.length + small.length;
  }
  const list = Buffer.concat(index); const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(files.length, 8); end.writeUInt16LE(files.length, 10); end.writeUInt32LE(list.length, 12); end.writeUInt32LE(at, 16);
  return Buffer.concat([...parts, list, end]);
}

const safe = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
/** Bold, code and addresses inside a line. */
const inline = (s) => s.split(/(`[^`]+`)/).map((p) => (p.startsWith('`') && p.length > 1 ? `<code>${safe(p.slice(1, -1))}</code>`
  : safe(p).replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>').replace(/\[([^\]]+)\]\((https:[^)\s]+)\)/g, '<a href="$2">$1</a>').replace(/&lt;(https:[^&\s]+)&gt;/g, '<a href="$1">$1</a>'))).join('');

/** "4. Make your own command" → "make-your-own-command", for the list of contents. */
const idOf = (s) => s.toLowerCase().replace(/^\d+\. /, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

/** The few things our guide uses: headings, words, lists, tables, a note and code. */
export function page(md) {
  const out = []; const lines = md.split('\n');
  for (let i = 0; i < lines.length;) {
    const take = (test) => { const got = []; while (i < lines.length && test(lines[i])) got.push(lines[i++]); return got; };
    const l = lines[i]; let m;
    if (l.startsWith('```')) { i += 1; const code = take((x) => !x.startsWith('```')); i += 1; out.push(`<div class="code"><button type="button" class="copy">Copy</button><pre><code>${safe(code.join('\n'))}</code></pre></div>`); }
    else if ((m = /^(#{1,3}) (.*)/.exec(l))) { i += 1; out.push(`<h${m[1].length} id="${idOf(m[2])}">${inline(m[2])}</h${m[1].length}>`); }
    else if (l.startsWith('|')) {
      const rows = take((x) => x.startsWith('|')).filter((x) => !/^\|[\s|-]+$/.test(x) || !x.includes('-')).map((x) => x.slice(1, -1).split(/(?<!\\)\|/).map((c) => c.trim()));
      const head = rows.shift(); const row = (r, tag) => `<tr>${r.map((c) => `<${tag}>${inline(c)}</${tag}>`).join('')}</tr>`;
      out.push(`<div class="table"><table>${head.some(Boolean) ? row(head, 'th') : ''}${rows.map((r) => row(r, 'td')).join('')}</table></div>`);
    } else if (/^- /.test(l)) out.push(`<ul>${take((x) => /^- /.test(x)).map((x) => `<li>${inline(x.slice(2))}</li>`).join('')}</ul>`);
    else if (/^\d+\. /.test(l)) out.push(`<ol>${take((x) => /^\d+\. /.test(x)).map((x) => `<li>${inline(x.replace(/^\d+\. /, ''))}</li>`).join('')}</ol>`);
    else if (l.startsWith('> ')) out.push(`<blockquote>${inline(take((x) => x.startsWith('> ')).map((x) => x.slice(2)).join(' '))}</blockquote>`);
    else if (!l.trim()) i += 1;
    else out.push(`<p>${inline(take((x) => x.trim() && !/^([#|>`]|- |\d+\. )/.test(x) || x === l && lines[i] === l).join(' '))}</p>`);
  }
  return out.join('\n');
}

// Copying: each box of code has its own button. Without the clipboard (an old browser), the words are selected instead.
const COPY = `document.addEventListener('click',function(e){var b=e.target.closest('.copy');if(!b)return;var c=b.parentNode.querySelector('code');
function say(w){b.textContent=w;b.classList.add('done');clearTimeout(b.t);b.t=setTimeout(function(){b.textContent='Copy';b.classList.remove('done')},1800)}
function pick(){var r=document.createRange();r.selectNodeContents(c);var s=getSelection();s.removeAllRanges();s.addRange(r);var ok=false;try{ok=document.execCommand('copy')}catch(x){}say(ok?'Copied':'Selected')}
if(navigator.clipboard&&navigator.clipboard.writeText)navigator.clipboard.writeText(c.textContent).then(function(){say('Copied')},pick);else pick()})`;

/** The whole page: what it is, the main button, what is on it, and the words. */
const SITE = 'https://porch.bd';
const whole = (title, name, body, file) => {
  const [, about] = /<\/h1>\s*<p>([\s\S]*?)<\/p>/.exec(body);
  const words = body.replace(/<h1[\s\S]*?<\/h1>\s*<p>[\s\S]*?<\/p>/, '');
  const parts = [...words.matchAll(/<h2 id="([^"]+)">([\s\S]*?)<\/h2>/g)].map(([, id, h]) => `<li><a href="#${id}">${h.replace(/^\d+\. /, '')}</a></li>`).join('');
  const tab = (href, label) => `<a href="${href}"${label === name ? ' aria-current="page"' : ''}>${label}</a>`;
  // what a chat shows when somebody sends the link: a cover (tools/bot-covers), the name and one line
  const line = about.replace(/<[^>]+>/g, '').replace(/"/g, '&quot;').split(/\. (?=[A-Z])/)[0].replace(/\.?$/, '.');
  const card = [['og:type', 'website'], ['og:site_name', 'Porch'], ['og:title', title], ['og:description', line], ['og:url', `${SITE}/bots/${file}.html`],
    ['og:image', `${SITE}/bots/${file === 'ai' ? 'index' : file}-cover.png`], ['og:image:width', 1200], ['og:image:height', 630]]
    .map(([k, v]) => `<meta property="${k}" content="${v}">`).join('');
  return `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>${title}</title><link rel="icon" href="/icon.svg">
<meta name="description" content="${line}">${card}<meta name="twitter:card" content="summary_large_image">
<style>
:root{color-scheme:light dark;--bg:#fff;--ink:#1c1e21;--grey:#606770;--soft:#f2f3f5;--line:#e1e3e7;--link:#0a66c2;--main:#0a66c2;--on:#fff;--card:#fff;--yes:#1a7f37}
@media (prefers-color-scheme:dark){:root{--bg:#18191a;--ink:#e6e7e9;--grey:#a5a9b0;--soft:#242628;--line:#36383c;--link:#6cb2ff;--main:#6cb2ff;--on:#0c1a2b;--card:#1f2022;--yes:#5fd080}}
*{box-sizing:border-box}html{scroll-behavior:smooth;scroll-padding-top:68px;-webkit-text-size-adjust:100%}
@media (prefers-reduced-motion:reduce){html{scroll-behavior:auto}}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.6 system-ui,sans-serif}
.top{position:sticky;top:0;z-index:2;background:var(--bg);border-bottom:1px solid var(--line)}
.top div{max-width:760px;margin:0 auto;padding:0 16px;display:flex;align-items:center;gap:6px;height:56px}
.top img{width:28px;height:28px;margin-right:auto}@media (max-width:420px){.top a{padding:6px 9px;font-size:15px}}
.top a{color:var(--grey);text-decoration:none;font-weight:600;padding:6px 12px;border-radius:99px}.top a[aria-current]{background:var(--soft);color:var(--ink)}
main{max-width:760px;margin:0 auto;padding:28px 16px 72px}
h1{font-size:30px;line-height:1.2;margin:0 0 8px}.about{margin:0 0 20px;color:var(--grey);font-size:17px}
h2{margin:48px 0 12px;font-size:22px;line-height:1.3}h3{margin:28px 0 8px;font-size:17px}p{margin:12px 0}
a{color:var(--link)}ul,ol{padding-left:22px}li{margin:6px 0}li::marker{color:var(--grey)}
code{background:var(--soft);border-radius:5px;padding:1px 5px;font-size:.9em;overflow-wrap:anywhere}
.get{display:flex;align-items:center;justify-content:center;min-height:50px;padding:0 22px;border-radius:14px;background:var(--main);color:var(--on);text-decoration:none;font-weight:700}
@media (min-width:560px){.get{display:inline-flex}}
.on{margin:24px 0 0;padding:14px 18px;border:1px solid var(--line);border-radius:16px;background:var(--card)}.on b{font-size:14px;color:var(--grey)}
.on ol{margin:6px 0 0;padding:0;list-style:none}.on li{margin:0}.on a{display:block;padding:7px 0;text-decoration:none}
@media (min-width:560px){.on ol{columns:2;column-gap:28px}}
.code{margin:12px 0 18px;border:1px solid var(--line);border-radius:14px;background:var(--soft);overflow:hidden}
.copy{float:right;margin:8px 8px 4px 12px;min-width:76px;height:36px;border:0;border-radius:10px;background:var(--main);color:var(--on);font:600 14px system-ui,sans-serif;cursor:pointer}
.copy.done{background:var(--yes);color:var(--bg)}a:focus-visible,.copy:focus-visible{outline:3px solid var(--link);outline-offset:2px}
pre{margin:0;padding:14px;font-size:14px;line-height:1.55;white-space:pre-wrap;overflow-wrap:anywhere}pre code{padding:0;background:none;font-size:inherit}
.table{overflow-x:auto}table{border-collapse:collapse;width:100%}td,th{border-bottom:1px solid var(--line);padding:10px 12px 10px 0;text-align:left;vertical-align:top}td:first-child{min-width:120px}
blockquote{margin:16px 0;padding:12px 16px;background:var(--soft);border-radius:14px}
</style></head><body>
<nav class="top"><div><img src="/icon.svg" alt="Porch">${tab('/bots/index.html', 'Guide')}${tab('/bots/ai.html', 'With AI')}${tab('/bots/api.html', 'Bot API')}</div></nav>
<main><h1>${title}</h1>
<p class="about">${about}</p>
<a class="get" href="/bots/porch-bot.zip" download>Download the kit</a>
<nav class="on" aria-label="On this page"><b>On this page</b><ol>${parts}</ol></nav>
${words}
</main><script>${COPY}</script></body></html>
`;
};

/** The rules for an AI, both guides and the API as one text, each part under a line of its own. */
export const forAi = (kit) => ['FOR_AI', 'README', 'AI', 'API'].map((f) => fs.readFileSync(path.join(kit, `${f}.md`), 'utf8').trim()).join(`\n\n${'='.repeat(60)}\n\n`) + '\n';

export function botPages(out, { api, publicKey, files }) {
  const kit = path.resolve('bot-kit'); const put = (name, what) => fs.writeFileSync(path.join(out, name), what);
  fs.mkdirSync(path.join(out, 'bots'), { recursive: true });
  if (api && publicKey) put('bot.json', JSON.stringify({ api, publicKey, files }));
  for (const [from, name, md, title, tab] of [['README.md', 'index.html', 'guide.md', 'Make a bot for Porch', 'Guide'], ['AI.md', 'ai.html', 'ai.md', 'Make a bot with AI', 'With AI'], ['API.md', 'api.html', 'api.md', 'Porch Bot API', 'Bot API']]) {
    const words = fs.readFileSync(path.join(kit, from), 'utf8');
    put(`bots/${name}`, whole(title, tab, page(words), name.replace('.html', ''))); put(`bots/${md}`, words);
  }
  // everything in one plain file, for people who let an AI write their bot; /llms.txt is where AIs look first
  put('bots/for-ai.txt', forAi(kit));
  put('llms.txt', `# Porch\n\n> A social app. People can make bots for it.\n\n- [Everything about making a bot, in one file](${SITE}/bots/for-ai.txt)\n- [Guide](${SITE}/bots/guide.md)\n- [Bots with AI](${SITE}/bots/ai.md)\n- [Porch Bot API](${SITE}/bots/api.md)\n`);
  for (const [from, to] of [['guide', 'index'], ['api', 'api']]) put(`bots/${to}-cover.png`, fs.readFileSync(path.resolve('tools/bot-covers', `${from}.png`)));
  put('bots/porch-bot.zip', zip(filesIn(kit).map((f) => ({ name: `porch-bot/${f}`, bytes: fs.readFileSync(path.join(kit, f)) }))));
}
