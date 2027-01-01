# Porch's file helper at Cloudflare

Photos and voice messages are saved at Cloudflare and handed out from there, so they hardly touch Supabase's limits.
For every file the helper asks Porch's database whether this person may save, open or delete it, so it needs no key or password.
Photos in chats open only with a link that works for ten minutes. If Cloudflare ever stops, the apps use Supabase again by themselves.
ID pictures never go through it.

Free every month: 10 GB of files and no charge for traffic. Free every day: 100,000 requests. New files stop at 9 GB (update 134), before Cloudflare would charge.

## Set it up once (about 5 minutes, no keys or passwords)

1. **Make the bucket.** [Cloudflare](https://dash.cloudflare.com) → **R2 Object Storage** → **Create bucket** → name `porch-photos` → **Create**. Leave public access off.
2. **Make the helper.** **Workers & Pages** → **Create** → **Worker** ("Hello World") → name `porch-photos` → **Deploy**.
3. **Put in the code.** **Edit code** → delete everything there → paste everything from [`photos.js`](photos.js) → **Deploy**.
4. **Connect the bucket.** Back on the helper's page: **Settings** or **Bindings** → **Add** → **R2 bucket** → Variable name `PHOTOS` (capital letters) → bucket `porch-photos` → save.
5. **Hourly check** (removes copies of photos that were deleted at Supabase). **Settings** → **Trigger events** → **Add** → **Cron** → once an hour (`0 * * * *`).

The helper's address looks like `https://porch-photos.<your name>.workers.dev`. It isn't secret.
It is in two places: `photosUrl` in `src/config.js` and `PHOTOS_URL` in `android/app/build.gradle.kts` (now `https://porch-photos.porch-bd.workers.dev`).

## Update it

Open the helper → **Edit code** → delete everything → paste everything from [`photos.js`](photos.js) → **Deploy**. Nothing else changes.
Database update 134 must be there first, 139 for videos and 140 for calls.

## Videos (update 139)

Videos are kept only here, never at Supabase and never in a backup, because each one is temporary.
The hourly check also deletes the ones whose last day has passed. For that it needs one variable:
**Settings** → **Variables** → **Add** → name `PUBLIC_KEY` → value: the public key of the website (`VITE_SUPABASE_ANON_KEY`, the one everybody's app already has; never the secret one).
How many videos, how long they stay and how much room they get: Porch → Staff tools → **Rules**. Cleaning up: Staff tools → **Videos** (owner only).

## Voice calls (update 140)

A call's sound goes through Cloudflare's relay (Realtime → TURN), so calls also work on mobile data and nobody sees where the other one is connected.
Free: 1,000 GB a month, about two million minutes; after that $0.05 for each GB. The helper gives each call its own password, only to the two people in it.

1. Cloudflare → **Realtime** → **TURN Server** → **Create** → name `porch-calls`. It shows an ID and, once, a token.
2. The helper → **Settings** → **Variables and Secrets** → **Add**: text `TURN_ID` = the ID, and **secret** `TURN_TOKEN` = the token. Never put the token anywhere else.

Without these two, calls ring but can't connect.

## Leave Supabase's storage completely (later)

New files are saved at both places for now, because older versions of the app look at Supabase. When nearly everyone has the new app:

1. The backup works (`BACKUP.md`). Its secrets are used here too.
2. GitHub → **Actions** → **Copy files to Cloudflare** → **Run workflow**. It must end with "Every file is at Cloudflare". It deletes nothing.
3. Change `ALSO_AT_SUPABASE` at the top of `photos.js` to `false` and paste the code in again.
4. Only after a good backup: the old files at Supabase can go. The bucket `voice` (a few old messages) and `verification-ids` stay there.

When Porch moves to another Supabase project, change `SUPABASE` at the top of `photos.js` and paste it in again.
