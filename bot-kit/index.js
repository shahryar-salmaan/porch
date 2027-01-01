// Starts the bot: node index.js (or npm start). The first time it asks for the secret key.
import { config, setup } from './core/config.js';
import { connect } from './core/api.js';
import { Bot } from './core/bot.js';

if (process.argv.includes('--setup') || !config.key) await setup();

// one command that goes wrong never stops the whole bot
process.on('unhandledRejection', (e) => console.error('⚠️ ', e?.message || e));

const bot = new Bot(await connect(config), config);
await bot.load();
process.on('SIGINT', () => { bot.store.saveNow(); console.log('\nStopped. Bye!'); process.exit(0); });
process.on('SIGTERM', () => { bot.store.saveNow(); process.exit(0); });
await bot.run();
