# Porch

A friendly social app: a feed, profiles, friends, badges and live status dots.
Anyone can sign up (18+). It runs as a website and as a native Android app
(see [ANDROID.md](ANDROID.md)). Everything is free at this size.

| Part | Service |
| --- | --- |
| Website code | React + Vite (this folder) |
| Android app | Kotlin + Jetpack Compose (`android/`) |
| Phone notifications | Firebase Cloud Messaging + a Supabase Edge Function |
| Accounts, database, photos, live updates | Supabase (free plan) |
| Website hosting | Vercel (free plan) |
| Code and bug reports | GitHub |

---

## What works in this version

- Sign up (no invite code; 18+), sign in, reset a forgotten password, show/hide password
- Feed with posts up to 280 characters and one photo, For You / Following / Friends tabs
- @mentions in posts and comments: suggestions while you type, the name becomes a link, and the person gets a notification
- Search for posts, people, pages and groups in one place (🔍 tab)
- Likes, comments and 🔁 reposts (a repost puts the post on your profile; there is no Share button), all updating live without refreshing
- Profiles with photo, bio, badges and your own posts; change your username
- Friend requests: send, accept, decline, remove
- Chat: one-to-one and group chats with replies, @mentions (with a notification), photos, edit and delete, typing indicators, and small profile pictures showing who has seen each message. Group admins add, remove and promote members and can add bots
- Active friends row (top of Chats): friends who are online now, plus Notes, a short 60-character line above your picture that lasts 24 hours, for friends or everyone. Tap a friend's note to reply privately
- Stories: photo (GIFs stay animated) or text stories that disappear after 24 hours, as rings at the top of the Feed. Reply in chat, see who viewed yours
- Follow system: follow anyone (or only friends, if they choose). Friends see each other's posts without following. Posts can be Public or Friends only
- Profile cover photo, animated profile pictures, and an About section: relationship status (the partner must confirm), current city, hometown, places lived, work, education, hobbies, website, birthday. Each person chooses who sees it
- Groups: public (anyone sees posts and joins) or private (findable, but posts are members-only; admins approve who joins). Admins and moderators remove posts and members. Find them under People → Groups
- Pages for businesses, creators and causes: people follow them (no friend requests), several admins can run one, and you switch into a page to post and reply to messages as it. Find them under People → Pages
- Up to 3 alternative profiles per person, each with its own name, photo, friends and posts. Switch from your picture in the top bar. Only admins can see which profiles belong to the same person
- Six badges, awarded automatically by the database (nobody can fake them)
- Live status dots: Online, Away, Do not disturb, Playing, Offline, plus an activity like "Playing Ludo"
- Privacy settings: choose who sees your status (everyone, friends, nobody), who can start a chat with you, and whether to share the app or website you're using
- Badges: blue for creators and businesses (admins approve), green for people who proved who they are with an ID (the owner approves; the ID is deleted), gold for official accounts
- Logged-in devices: see every device you're logged in on and log any of them out
- Settings for theme (light, dark, automatic), changing email or password, and downloading your data
- Bots: developers make chat bots in Settings → Developer (see bot-kit/README.md). Posting and reading the feed need admin approval
- Block people, report posts, delete your own posts and comments
- Delete your account and everything in it
- Staff roles (owner, admin, moderator, support) with an Admin dashboard: overview, users (search, suspend, ban, unban), reports, verification, staff, bots and an audit log. Nobody can read private chats, only messages that someone reports. See [STAFF.md](STAFF.md)
- Spam limits: one account can only post, comment, message and send friend requests so fast
- Error messages in plain words (technical details go to the browser console only)
- Installable to the Android home screen, or as the native Android app
- English by default. Bangla is an optional setting under Settings → Language
- Light and dark mode, follows the phone's setting

- Native Android app (APK), built automatically by GitHub: push notifications, chat heads, quick reply, update notices, experimental activity sharing. See [ANDROID.md](ANDROID.md)

- 🔔 Notifications for likes, comments, friend requests and mentions, with an unread count; choose which ones you get in Settings → Notifications

---

## Set it up (about 30 minutes, once)

### 1. Make three free accounts

- [github.com](https://github.com)
- [supabase.com](https://supabase.com) (sign in with GitHub)
- [vercel.com](https://vercel.com) (sign in with GitHub)

### 2. Create the database

1. In Supabase, click **New project**. Pick the **Singapore** region (closest to Bangladesh). Save the database password somewhere safe.
2. When it's ready, open **SQL Editor → New query**.
3. Open `supabase/schema.sql` from this folder, copy all of it, paste it in, and press **Run**. You should see "Success".
   Then do the same, one at a time and in order, with each file in `supabase/migrations/`
   (`001_…`, `002_…`, `003_…`). If `003` ever stops with an error, run `001` again and then `003` again.
4. Open **Authentication → URL Configuration**. For now set **Site URL** to `http://localhost:5173`. You will change it after step 5.
5. Optional for testing: Supabase's built-in email can only send a few emails per hour. If testers get stuck waiting for confirmation emails, go to **Authentication → Sign In / Providers → Email** and turn off **Confirm email**.

(`schema.sql` still prints an invite code. You can ignore it: migration `003` switches invite codes off.)

### 3. Get your two keys

In Supabase, open **Project Settings → API** (or the **Connect** button). Copy:

- the **Project URL**
- the **anon** or **publishable** key (safe to put in the app)

Never copy the **service_role** / **secret** key into this project or GitHub.

### 4. Run it on your computer (optional but useful)

1. Install [Node.js](https://nodejs.org) (the LTS version).
2. In this folder, copy `.env.example` to a new file named `.env` and paste in your two keys.
3. Open a terminal in this folder and run:

   ```
   npm install
   npm run dev
   ```

4. Open the address it shows (usually http://localhost:5173).

### 5. Put it on GitHub and online

1. On GitHub, create a new **private** repository named `porch`. (The Android section explains when it can become public.)
2. Upload this folder to it, either with **GitHub Desktop** or with:

   ```
   git init
   git add .
   git commit -m "Porch test version"
   git branch -M main
   git remote add origin https://github.com/YOUR-NAME/porch.git
   git push -u origin main
   ```

   The `.env` file is ignored on purpose, so your keys stay off GitHub.
3. On Vercel, click **Add New → Project** and import the `porch` repository. Vercel detects Vite by itself.
4. Before pressing Deploy, open **Environment Variables** and add both:
   - `VITE_SUPABASE_URL` = your Project URL
   - `VITE_SUPABASE_ANON_KEY` = your anon / publishable key
5. Press **Deploy**. You get an address like `porch-yourname.vercel.app`.
6. Back in Supabase **Authentication → URL Configuration**: set **Site URL** to that Vercel address, and add `http://localhost:5173` under **Redirect URLs**.

From now on, every push to GitHub updates the website automatically.

### 6. Make yourself the owner

1. Open your Vercel address and sign up. Make accounts through the app, not with Supabase's **Add user** button.
2. In Supabase **SQL Editor**, run (with your username):

   ```sql
   update public.profiles set is_founder = true where username = 'yourusername';
   insert into public.staff_roles (owner_id, role)
   select po.owner_id, 'owner'
     from public.profile_owners po join public.profiles p on p.id = po.profile_id
    where p.username = 'yourusername'
   on conflict (owner_id) do update set role = 'owner';
   ```

3. Refresh Porch. You now have the 👑 Founder badge and an **Admin** tab. Add other staff there (see [STAFF.md](STAFF.md)).

### Updating the database later

When Porch gets new features, the changes come as numbered files in `supabase/migrations`.
Run each new one once, in order, in Supabase > SQL Editor (paste the whole file, press Run).
They are safe to run twice. Never re-run `schema.sql` on a database that already has data.

**Already running Porch from before?** Run `supabase/migrations/003_public_launch.sql` now. It keeps every
account, post and message, switches invite codes off (old codes are archived), adds staff roles (your Founder
account becomes the owner), spam limits, mentions, search, notification settings and phone push support.

### 7. Invite people

Send them your Vercel link (and the Android link from [ANDROID.md](ANDROID.md)). No code is needed.
To keep sign-ups real, leave **Confirm email** on in Supabase (**Authentication → Sign In / Providers → Email**);
for more than a few emails an hour, add your own email sender under **Authentication → Emails → SMTP Settings**.

### 8. Install on an Android phone

Open the Vercel link in **Chrome**, tap the **⋮** menu, then **Add to Home screen** or **Install app**.
Porch then opens full-screen like a normal app.

---

## Android app

The Android app is now a native app (Kotlin) in the `android/` folder, with app ID `com.porch.app`.
Building, push notifications, chat heads, update notices and installing are all explained in **[ANDROID.md](ANDROID.md)**.

To link the website's Settings → Developer page to the download, add `VITE_ANDROID_DOWNLOAD_URL`
(for example `https://github.com/yourname/porch-releases/releases/latest`) to Vercel's environment variables.

---

## Good to know

- **Photos must come from your own Supabase storage.** The database refuses image addresses from anywhere else (this stops tracking pixels in chats). If you later put Supabase behind your own domain, update the `image_url` / `avatar_url` checks in `schema.sql`.
- **Reports keep a copy.** When something is reported, the report saves a copy of it, so deleting the post, message or chat afterwards doesn't hide it from you.
- **Typing indicators are not private.** Someone technical who knows a chat's ID could see who is typing in it, but never what they write.

- **Logging out a device** stops it from staying logged in. It can take up to an hour (until its current login expires) to be fully kicked out. "Log out everywhere else" works the same way.

- **Switching profile applies to all your devices.** If you switch to an alternative profile on your phone, your laptop switches too after it reloads.
- **Admins see linked profiles on reports.** When a post is reported, the Admin page shows the other profiles of the same person, so a ban can't be dodged with an alternative profile.

- **Status privacy is enforced by the database.** Each person picks in Settings → Privacy who sees their status and activity: everyone, only friends (the default), or nobody. Sharing activity is off until they switch it on (on Android: Settings → Activity sharing).

- **The free Supabase project pauses after a week with too little activity.** Supabase emails a warning first; opening the project dashboard keeps it awake.
- **Photos are shrunk before upload** (to 1280 px, profile photos 512 px) so the 1 GB free storage lasts.
- **Renaming the app later:** change `src/config.js`, the `<title>` in `index.html`, `public/manifest.webmanifest`, and `app_name` in `android/app/src/main/res/values/strings.xml`. Never change the Android app ID.
- **Changing any wording:** every word shown on the website is in `src/lib/i18n.jsx`, English first, then Bangla (optional; missing Bangla falls back to English). The Android app's words are in its screen files under `android/app/src/main/java/com/porch/app/ui/`.
- **Changing badge rules:** edit the `profile_badges` view in `supabase/schema.sql` and run the new version of that part in the SQL Editor.
- **Bugs:** ask testers to report them in your GitHub repository's **Issues** tab.

## Where things are

```
supabase/schema.sql      the whole database, for a brand-new project
supabase/migrations/     database updates, run in order (003 = public launch, staff roles, push)
supabase/functions/push/ sends phone notifications (see ANDROID.md)
supabase/tests/          database tests (run.sh, needs a local PostgreSQL)
src/config.js            app name, badge icons, status colours
src/lib/i18n.jsx         every word on the website, in English and Bangla
src/lib/feedback.jsx     pop-up messages and confirm boxes
src/lib/util.js          friendlyError: turns errors into plain words
src/App.jsx              sign-in check and page switching
src/components/
  Auth.jsx               sign in, sign up, password reset
  Feed.jsx               new-post box and the feed
  PostCard.jsx           one post, likes, comments, report / block / delete
  Mentions.jsx           @mention suggestions and links
  Search.jsx             search for posts, people, pages and groups
  Profile.jsx            profile page and profile editor
  People.jsx             friend requests, friends, everyone
  Settings.jsx           settings sections (account, privacy, notifications ...)
  SettingsMore.jsx       verification, devices, theme, login details, bots
  Admin.jsx              staff dashboard
  Chat.jsx               chat list, conversations, groups
src/lib/live.js          live updates and status dots
android/                 the native Android app (ANDROID.md)
ANDROID.md               build, push, updates and installing the Android app
STAFF.md                 staff roles and permissions
BOTS.md, bot-kit/        bots: notes, and the kit with its guide for people who make them
public/                  website icon and home-screen install settings
.github/workflows/       GitHub Actions: build the Android app, make the signing key
```
