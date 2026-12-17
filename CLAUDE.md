# Porch: notes for Claude Code

Porch is a social app for Bangladesh first (English UI by default), in testing
with 10-20 invited people. The owner is a beginner programmer: explain changes
in plain words and keep setup steps simple.

## Stack
- React 19 + Vite, plain JavaScript (no TypeScript), hash routing in `src/App.jsx`.
- Supabase: Postgres with row level security, auth, storage (`photos` bucket), realtime.
- The whole database is `supabase/schema.sql`, written to run once on an empty project.
  For a database that already exists, write a separate migration file instead of re-running it.
- Android app: Capacitor, built by GitHub Actions (`.github/workflows/android.yml`).
- Bots: `bot_*` SQL functions called with a secret key; guide in `BOTS.md`.

## Rules that matter
- Security lives in the database (RLS policies and security-definer functions), not the app.
  Every new table needs RLS and policies; every new function needs explicit grants.
- Profiles are separate from accounts. `profile_owners` (private) links them; `me()` is the
  profile in use and `owns(p)` checks ownership. Never expose which profiles share an account,
  except to admins (`linked_profiles`). Photos are stored in folders named after the profile id.
- Admins must not read private chats, only reported messages.
- Bots chat freely; posting and reading the feed need admin approval. Bots never start chats.
- All words shown in the app go in `src/lib/i18n.jsx` (`en`; Bangla `bn` is optional and falls back to English).
- Name and branding: `src/config.js`, `index.html`, `public/manifest.webmanifest`, `capacitor.config.json`.

## Commands
- `npm install`, then `npm run dev` (needs `.env` with `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`).
- `npm run build` to check the app compiles.
