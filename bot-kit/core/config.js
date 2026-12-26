// Your settings are in config.json (made the first time you start). Never share that file: it has your secret key.
import fs from 'node:fs';
import { createInterface } from 'node:readline/promises';

const FILE = new URL('../config.json', import.meta.url);
const USUAL = {
  key: '',                                   // porchbot_… from Porch, Settings, Developer
  prefix: '/',                               // what commands start with
  owners: [],                                // your own username(s): may use "bot owner" commands
  site: 'https://porch-alpha.vercel.app',    // where Porch is
  ai: { url: '', key: '', model: '', about: 'You are a friendly helper in a chat app. Answer in a few short sentences.' },
};

const saved = fs.existsSync(FILE) ? JSON.parse(fs.readFileSync(FILE, 'utf8')) : {};
export const config = { ...USUAL, ...saved, ai: { ...USUAL.ai, ...saved.ai } };
if (process.env.PORCH_BOT_KEY) config.key = process.env.PORCH_BOT_KEY;
if (process.env.PORCH_SITE) config.site = process.env.PORCH_SITE;

export async function setup() {
  if (!process.stdin.isTTY) { console.error('No secret key yet. Run "npm run setup", or set PORCH_BOT_KEY.'); process.exit(1); }
  const ask = createInterface({ input: process.stdin, output: process.stdout });
  console.log('\nMake a bot in Porch first: Settings, Developer: bots (on the website).\n');
  let key = '';
  while (!/^porchbot_\w{10,}$/.test(key)) key = (await ask.question('Paste its secret key (porchbot_…): ')).trim() || config.key;
  const owner = (await ask.question('Your own Porch username (for owner commands): ')).trim().replace(/^@/, '').toLowerCase();
  const prefix = (await ask.question('What should commands start with? [/] ')).trim() || '/';
  ask.close();
  Object.assign(config, { key, prefix, owners: owner ? [owner] : config.owners });
  fs.writeFileSync(FILE, `${JSON.stringify(config, null, 2)}\n`, { mode: 0o600 });
  console.log('\nSaved in config.json. Keep that file to yourself.\n');
}
