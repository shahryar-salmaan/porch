import fs from 'node:fs';
import path from 'node:path';
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';
import { APP } from './src/config.js';
import { botPages } from './tools/bot-pages.mjs';

// The smooth 3D emoji pictures (src/lib/emoji.jsx) come from an npm package: served from
// there while developing, and copied into the built site as /emoji/ (not kept in git).
const EMOJI = path.resolve('node_modules/@lobehub/fluent-emoji-3d/assets');
function emojiAssets() {
  return {
    name: 'porch-emoji',
    configureServer(server) {
      server.middlewares.use('/emoji/', (req, res, next) => {
        const file = path.join(EMOJI, path.basename(decodeURIComponent((req.url || '').split('?')[0])));
        if (!file.endsWith('.webp') || !fs.existsSync(file)) return next();
        res.setHeader('Content-Type', 'image/webp');
        fs.createReadStream(file).pipe(res);
      });
    },
    closeBundle() {
      if (fs.existsSync(EMOJI)) fs.cpSync(EMOJI, path.resolve('dist/emoji'), { recursive: true });
      // the licence notice for the emoji pictures and the font goes with them
      if (fs.existsSync('THIRD_PARTY_NOTICES.md')) fs.copyFileSync('THIRD_PARTY_NOTICES.md', path.resolve('dist/emoji/NOTICE.txt'));
    },
  };
}

// Places to choose from for a post: one list for both apps, kept with the Android app.
const PLACES = path.resolve('android/app/src/main/assets/places_bd.tsv');
function placeList() {
  return {
    name: 'porch-places',
    configureServer(server) {
      server.middlewares.use('/places_bd.tsv', (req, res) => { res.setHeader('Content-Type', 'text/plain; charset=utf-8'); fs.createReadStream(PLACES).pipe(res); });
    },
    closeBundle() { fs.copyFileSync(PLACES, path.resolve('dist/places_bd.tsv')); },
  };
}

// The guide and the kit for people who make bots (bot-kit/), and where the server is.
function botKit() {
  let config;
  return {
    name: 'porch-bots',
    configResolved(c) { config = c; },
    closeBundle() {
      const env = loadEnv(config.mode, process.cwd(), 'VITE_');
      botPages(path.resolve(config.build.outDir), { api: env.VITE_SUPABASE_URL, publicKey: env.VITE_SUPABASE_ANON_KEY, files: APP.photosUrl });
    },
  };
}

export default defineConfig({
  // JSX goes through src/lib/words, which turns emoji in any text into the same pictures everywhere.
  plugins: [react({ jsxImportSource: 'porch-words' }), emojiAssets(), placeList(), botKit()],
  resolve: { alias: { 'porch-words': path.resolve('src/lib/words') } },
  build: {
    rollupOptions: {
      output: {
        // Libraries change rarely: kept apart, so an update to Porch doesn't download them again.
        manualChunks: (id) => (/node_modules\/(react|react-dom|scheduler|@supabase)\//.test(id) ? 'vendor' : undefined),
      },
    },
  },
});
