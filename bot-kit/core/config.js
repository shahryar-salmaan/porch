// Your settings are in config.json (made the first time you start). Never share that file: it has your secret key.
import fs from 'node:fs';
import { createInterface } from 'node:readline/promises';

const QUESTION = 'Paste its secret key (press and hold, then Paste): ';
const FILE = new URL('../config.json', import.meta.url);
const USUAL = {
  key: '',                                   // porchbot_… from Porch, Settings, Developer
  prefix: '/',                               // what commands start with
  owners: [],                                // your own username(s): may use "bot owner" commands
  roles: {},                                 // roles of your own: { "helper": ["sam", "nadia"] }, then a command can say who: 'helper'
  logs: true,                                // shows in the terminal what your bot does
  site: 'https://porch.bd',    // where Porch is
  ai: {                                      // the guide "Make a bot with AI" explains these
    url: '', key: '', model: '',             // from your AI service
    about: 'You are a friendly helper in a chat app. Answer in a few short sentences.',   // who your bot is
    waits: 2,                                // seconds it lets somebody finish before it answers
    remembers: 20,                           // how many of the last messages in each chat it knows
    perPerson: 40, perDay: 400,              // answers a day, for one person and for all together (you are not counted)
    hearsGroup: false,                       // true: it also knows what was said in a group before it was called
    more: {},                                // anything else your AI service wants to be sent
  },
};

const saved = fs.existsSync(FILE) ? JSON.parse(fs.readFileSync(FILE, 'utf8')) : {};
export const config = { ...USUAL, ...saved, ai: { ...USUAL.ai, ...saved.ai } };
if (process.env.PORCH_BOT_KEY) config.key = process.env.PORCH_BOT_KEY;
if (process.env.PORCH_OWNER) config.owners = process.env.PORCH_OWNER.split(',').map((o) => o.trim().replace(/^@/, '').toLowerCase()).filter(Boolean);
for (const [name, at] of [['AI_URL', 'url'], ['AI_KEY', 'key'], ['AI_MODEL', 'model']]) if (process.env[name]) config.ai[at] = process.env[name].trim();
if (process.env.PORCH_SITE) config.site = process.env.PORCH_SITE;

/** Takes the key off the screen again: a screenshot or somebody beside you must not give it away. */
function hide(key) {
  const rows = Math.ceil((QUESTION.length + key.length) / (process.stdout.columns || 80));
  process.stdout.write(`\x1b[${rows}A\x1b[J`); console.log('Secret key: ✓ (hidden, so a screenshot is safe)');
}

export async function setup() {
  if (!process.stdin.isTTY) { console.error('No secret key yet. Run "npm run setup", or set PORCH_BOT_KEY.'); process.exit(1); }
  const ask = createInterface({ input: process.stdin, output: process.stdout });
  console.log('\nFirst make a bot in Porch: Settings, then Developer. It shows a secret key; copy it.\nLost the key? Open your bot there and press "New key".\n');
  let key = '';
  for (;;) {
    key = (await ask.question(QUESTION)).trim() || config.key;
    if (/^porchbot_\w{10,}$/.test(key)) { hide(key); break; }
    console.log('That is not a whole key. It starts with porchbot_ and has no spaces. Copy it again.\n');
  }
  const owner = (await ask.question('Your own Porch username (for owner commands): ')).trim().replace(/^@/, '').toLowerCase();
  const prefix = (await ask.question('What should commands start with? [/] ')).trim() || '/';
  ask.close();
  Object.assign(config, { key, prefix, owners: owner ? [owner] : config.owners });
  fs.writeFileSync(FILE, `${JSON.stringify(config, null, 2)}\n`, { mode: 0o600 });
  console.log('\nSaved in config.json. Keep that file to yourself.\n');
}
