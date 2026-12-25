# Porch's photo helper at Cloudflare

Photos from posts and profiles are handed out by Cloudflare, so they hardly touch Supabase's 5 GB of traffic a month.
Uploading and deleting still go through Supabase, with all its rules. If Cloudflare ever stops, the apps load the photos from Supabase again by themselves.
Chat photos, voice messages and ID pictures never go through it.

Free every month: 10 GB of copies and no charge for traffic. Free every day: 100,000 photo requests.

## Set it up once (about 5 minutes, no keys or passwords)

1. **Make the bucket.** [Cloudflare](https://dash.cloudflare.com) → **R2 Object Storage** → **Create bucket** → name `porch-photos` → **Create**. Leave public access off.
2. **Make the helper.** **Workers & Pages** → **Create** → **Worker** ("Hello World") → name `porch-photos` → **Deploy**.
3. **Put in the code.** **Edit code** → delete everything there → paste everything from [`photos.js`](photos.js) → **Deploy**.
4. **Connect the bucket.** Back on the helper's page: **Settings** or **Bindings** → **Add** → **R2 bucket** → Variable name `PHOTOS` (capital letters) → bucket `porch-photos` → save.
5. **Hourly check** (removes copies of deleted photos). **Settings** → **Trigger events** → **Add** → **Cron** → once an hour (`0 * * * *`).

The helper's address looks like `https://porch-photos.<your name>.workers.dev`. It isn't secret.
It is in two places: `photosUrl` in `src/config.js` and `PHOTOS_URL` in `android/app/build.gradle.kts` (now `https://porch-photos.porch-bd.workers.dev`).

When Porch moves to another Supabase project, change `ORIGIN` at the top of `photos.js` and paste it in again.
