// Puts what people need for making bots on the website (called by vite.config.js after each build):
//   /bot.json           where the server is; the bot kit asks this when it starts, so bots go on working after a move
//   /bots/index.html    the guide (bot-kit/README.md) as a page, /bots/api.html the Porch Bot API (bot-kit/API.md)
//   /bots/guide.md, /bots/api.md   the same as files, /bots/porch-bot.zip the kit itself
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

/** The few things our guide uses: headings, words, lists, tables, a note and code. */
export function page(md) {
  const out = []; const lines = md.split('\n');
  for (let i = 0; i < lines.length;) {
    const take = (test) => { const got = []; while (i < lines.length && test(lines[i])) got.push(lines[i++]); return got; };
    const l = lines[i]; let m;
    if (l.startsWith('```')) { i += 1; const code = take((x) => !x.startsWith('```')); i += 1; out.push(`<pre><code>${safe(code.join('\n'))}</code></pre>`); }
    else if ((m = /^(#{1,3}) (.*)/.exec(l))) { i += 1; out.push(`<h${m[1].length}>${inline(m[2])}</h${m[1].length}>`); }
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

const whole = (title, body) => `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>${title}</title><link rel="icon" href="/icon.svg">
<style>
:root{color-scheme:light dark;--bg:#fff;--ink:#1c1e21;--soft:#f2f3f5;--line:#dfe1e5;--link:#0a66c2}
@media (prefers-color-scheme:dark){:root{--bg:#18191a;--ink:#e6e7e9;--soft:#26282b;--line:#3a3c40;--link:#6cb2ff}}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.6 system-ui,sans-serif}
main{max-width:760px;margin:0 auto;padding:24px 16px 64px}
h1{font-size:28px;line-height:1.25}h2{margin-top:40px;font-size:21px}h3{margin-top:28px;font-size:17px}
a{color:var(--link)}code{background:var(--soft);border-radius:5px;padding:1px 5px;font-size:.9em;overflow-wrap:anywhere}
pre{background:var(--soft);border-radius:10px;padding:12px 14px;overflow-x:auto}pre code{padding:0;overflow-wrap:normal}
.table{overflow-x:auto}table{border-collapse:collapse;width:100%}td,th{border-bottom:1px solid var(--line);padding:8px 10px 8px 0;text-align:left;vertical-align:top}
blockquote{margin:16px 0;padding:10px 14px;background:var(--soft);border-radius:10px}
.get{display:inline-block;margin:4px 8px 4px 0;padding:10px 16px;border-radius:10px;background:var(--soft);text-decoration:none;font-weight:600}
</style></head><body><main>
${body.replace('</h1>', '</h1>\n<p><a class="get" href="/bots/porch-bot.zip" download>Download the kit</a><a class="get" href="/bots/index.html">Guide</a><a class="get" href="/bots/api.html">Bot API</a></p>')}
</main></body></html>
`;

export function botPages(out, { api, publicKey, files }) {
  const kit = path.resolve('bot-kit'); const put = (name, what) => fs.writeFileSync(path.join(out, name), what);
  fs.mkdirSync(path.join(out, 'bots'), { recursive: true });
  if (api && publicKey) put('bot.json', JSON.stringify({ api, publicKey, files }));
  for (const [from, name, md, title] of [['README.md', 'index.html', 'guide.md', 'Make a bot for Porch'], ['API.md', 'api.html', 'api.md', 'Porch Bot API']]) {
    const words = fs.readFileSync(path.join(kit, from), 'utf8');
    put(`bots/${name}`, whole(title, page(words))); put(`bots/${md}`, words);
  }
  put('bots/porch-bot.zip', zip(filesIn(kit).map((f) => ({ name: `porch-bot/${f}`, bytes: fs.readFileSync(path.join(kit, f)) }))));
}
