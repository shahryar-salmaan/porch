# Porch

A friendly social app: a feed, profiles, friends, badges and live status dots.
This is the **test version**: invite-only, for a small group of friends and family.

It runs as a website, can be installed to an Android home screen, and later
will be wrapped as an Android app. Everything is free at this size.

| Part | Service |
| --- | --- |
| Website code | React + Vite (this folder) |
| Accounts, database, photos, live updates | Supabase (free plan) |
| Website hosting | Vercel (free plan) |
| Code and bug reports | GitHub |

---

## What works in this version

- Sign up with an invite code, sign in, reset a forgotten password
- Feed with posts up to 280 characters and one photo, Everyone / Friends tabs
- Likes, comments and 🔁 reposts (a repost puts the post on your profile; there is no Share button), all updating live without refreshing
- Profiles with photo, bio, badges and your own posts; change your username
- Friend requests: send, accept, decline, remove
- Chat: one-to-one and group chats with replies, @mentions (with a notification), photos, edit and delete, typing indicators, and small profile pictures showing who has seen each message. Group admins add, remove and promote members and can add bots
- Active friends row (top of Chats): friends who are online now, plus Notes, a short 60-character line above your picture that lasts 24 hours, for friends or everyone. Tap a friend's note to reply privately
- Stories: photo (GIFs stay animated) or text stories that disappear after 24 hours, as rings at the top of the Feed. Reply in chat, see who viewed yours
- Follow system: follow anyone (or only friends, if they choose). Friends see each other's posts without following. Posts can be Public or Friends only; the Feed has Everyone / Following / Friends tabs
- Profile cover photo, animated profile pictures, and an About section: relationship status (the partner must confirm), current city, hometown, places lived, work, education, hobbies, website, birthday. Each person chooses who sees it
- Groups: public (anyone sees posts and joins) or private (findable, but posts are members-only; admins approve who joins). Admins and moderators remove posts and members. Find them under People → Groups
- Pages for businesses, creators and causes: people follow them (no friend requests), several admins can run one, and you switch into a page to post and reply to messages as it. Find them under People → Pages
- Up to 3 alternative profiles per person, each with its own name, photo, friends and posts. Switch from your picture in the top bar. Only admins can see which profiles belong to the same person
- Six badges, awarded automatically by the database (nobody can fake them)
- Live status dots: Online, Away, Do not disturb, Playing, Offline, plus an activity like "Playing Ludo"
- Privacy settings: choose who sees your status (everyone, friends, nobody), who can start a chat with you, and whether to share the app or website you're using
- Blue tick: people request verification in Settings; admins approve it (Verified, Creator, Business, Official)
- Logged-in devices: see every device you're logged in on and log any of them out
- Settings for theme (light, dark, automatic), changing email or password, and downloading your data
- Bots: developers make chat bots in Settings → Developer (see BOTS.md). Posting and reading the feed need admin approval
- Block people, report posts, delete your own posts and comments
- Delete your account and everything in it
- Admin: review reported posts and chat messages, remove them, ban people (covers all their profiles and bots), give or remove blue ticks, approve verification and bot requests, manage invite codes. Admins can't read private chats, only messages that someone reports
- Installable to the Android home screen
- English by default. Bangla is an optional setting under Settings → Language
- Light and dark mode, follows the phone's setting

- Android app (APK), built automatically by GitHub and published on your Releases page

- 🔔 Notifications for likes, comments and friend requests, with an unread count

Not yet: push notifications on the phone, and the separate Messenger app with chat heads.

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
4. Open **Authentication → URL Configuration**. For now set **Site URL** to `http://localhost:5173`. You will change it after step 5.
5. Optional for testing: Supabase's built-in email can only send a few emails per hour. If testers get stuck waiting for confirmation emails, go to **Authentication → Sign In / Providers → Email** and turn off **Confirm email**.

When it finishes, the results panel shows **Your first invite code** (8 random letters and numbers, usable 5 times). Copy it; you need it in step 6. If you lose it, find it under **Table Editor → invite_codes**.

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

### 6. Make yourself the Founder

1. Open your Vercel address and sign up with your first invite code. Every account must sign up through the app: accounts made with Supabase's **Add user** button are refused because they have no invite code.
2. In Supabase **SQL Editor**, run (with your username):

   ```sql
   update public.profiles set is_founder = true, is_admin = true where username = 'yourusername';
   ```

3. Refresh Porch. You now have the 👑 Founder badge and an **Admin** tab.

### Updating the database later

When Porch gets new features, the changes come as numbered files in `supabase/migrations`.
Run each new one once, in order, in Supabase > SQL Editor (paste the whole file, press Run).
Never re-run `schema.sql` on a database that already has data.

### 7. Invite testers

On the **Admin** tab, create an invite code (for example `FAMILY-2027`, 10 uses) and send it with your Vercel link.
Turn a code off any time.

### 8. Install on an Android phone

Open the Vercel link in **Chrome**, tap the **⋮** menu, then **Add to Home screen** or **Install app**.
Porch then opens full-screen like a normal app.

---

## Android app (APK)

GitHub builds the Android app for you, so you don't need Android Studio.
The app is the same Porch website inside an app wrapper (Capacitor), so every
feature works the same and every website update can go into a new APK.

### One-time setup

1. **Keep the GitHub repository private for now.** The key-making step refuses to run on a public one, so nobody else can download your key.
2. **Check the app ID** in `capacitor.config.json` (`com.shahryar.socialapp`). Change it now if you want; after testers install the app it should never change.
3. **Make the signing key:** on GitHub open **Actions → Make Android signing key (run once) → Run workflow**.
   When it finishes (about 1 minute), open the run and download **porch-signing-key**. Unzip it and follow its `READ-ME.txt`.
   Keep that folder safe and private: every future update must be signed with this same key.
4. **Add the website secrets:** in **Settings → Secrets and variables → Actions**, add:
   - `VITE_SUPABASE_URL` = your Supabase Project URL
   - `VITE_SUPABASE_ANON_KEY` = your anon / publishable key
   - `VITE_SITE_URL` = your Vercel address, for example `https://porch-yourname.vercel.app`

   With the two key secrets from step 3, that makes five secrets in total.

### Build a new version

- **Test build:** **Actions → Build Android app → Run workflow**. After about 5 to 10 minutes, download **Porch-apk** from the finished run.
- **Release for testers:** create a version tag, for example on GitHub **Releases → Draft a new release → Choose a tag → type `v0.1.0` → Create new tag → Publish**.
  The build runs by itself and adds `Porch.apk` to that release.

### Getting the APK to testers

Releases of a **private** repository can't be opened by anyone except you. Pick one:

- **Make the repository public** (Settings → General → Danger Zone → Change visibility) *after* you have saved the signing key and added it as a secret.
  Secrets stay hidden even on a public repository, and the Supabase keys in the app are the public ones, so this is safe. Then send testers the release link.
- **Or keep it private** and share `Porch.apk` another way: download it from the release (or the Actions run), upload it to Google Drive, and send the Drive link.

Each build gets a higher version number automatically, so testers can install updates over the old version without losing their sign-in.

### Installing on a phone

Testers open the link on their phone, download `Porch.apk`, open it, and allow their browser to
"install unknown apps" when Android asks. Email links (sign-up confirmation, password reset) open the website;
after that, people sign in inside the app as usual.

Google is rolling out a rule that Android apps from outside the Play Store must come from a registered developer,
reaching all countries during 2027. Before it reaches Bangladesh, register a free **limited distribution** account
in the Android Developer Console (up to 50 devices, no fee) and register the app ID there, so installs keep working normally.

---

## Good to know

- **Photos must come from your own Supabase storage.** The database refuses image addresses from anywhere else (this stops tracking pixels in chats). If you later put Supabase behind your own domain, update the `image_url` / `avatar_url` checks in `schema.sql`.
- **Reports keep a copy.** When something is reported, the report saves a copy of it, so deleting the post, message or chat afterwards doesn't hide it from you.
- **Typing indicators are not private.** Someone technical who knows a chat's ID could see who is typing in it, but never what they write.

- **Logging out a device** stops it from staying logged in. It can take up to an hour (until its current login expires) to be fully kicked out. "Log out everywhere else" works the same way.

- **Switching profile applies to all your devices.** If you switch to an alternative profile on your phone, your laptop switches too after it reloads.
- **Admins see linked profiles on reports.** When a post is reported, the Admin page shows the other profiles of the same person, so a ban can't be dodged with an alternative profile.

- **Status privacy is enforced by the database.** Each person picks in Settings → Privacy who sees their status and activity: everyone, only friends (the default), or nobody. Sharing the app or website someone is using is off until they switch it on (those two features are coming next).

- **The free Supabase project pauses after a week with too little activity.** Supabase emails a warning first; opening the project dashboard keeps it awake.
- **Photos are shrunk before upload** (to 1280 px, profile photos 512 px) so the 1 GB free storage lasts.
- **Renaming the app later:** change `src/config.js`, the `<title>` in `index.html`, `public/manifest.webmanifest` and `capacitor.config.json`.
- **Changing any wording:** every word shown in the app is in `src/lib/i18n.jsx`, English first, then Bangla. Edit both.
- **Changing badge rules:** edit the `profile_badges` view in `supabase/schema.sql` and run the new version of that part in the SQL Editor.
- **Bugs:** ask testers to report them in your GitHub repository's **Issues** tab.

## Where things are

```
supabase/schema.sql      database tables, security rules, badges, invite codes, photo storage
src/config.js            app name, badge icons, status colours
src/lib/i18n.jsx         every word in the app, in English and Bangla
src/App.jsx              sign-in check and page switching
src/components/
  Auth.jsx               sign in, sign up, password reset
  Feed.jsx               new-post box and the feed
  PostCard.jsx           one post, likes, comments, report / block / delete
  Profile.jsx            profile page and profile editor
  People.jsx             friend requests, friends, everyone
  Settings.jsx           status, blocked people, sign out, delete account
  Admin.jsx              reports and invite codes
src/components/Chat.jsx  chat list, conversations, groups
src/components/SettingsMore.jsx  verification, devices, theme, login details, bots
src/lib/live.js          live updates and status dots
BOTS.md                  guide for bot developers
public/                  app icon and home-screen install settings
assets/                  Android app icon and splash screen images
capacitor.config.json    Android app name and app ID
.github/workflows/       GitHub Actions: build the APK, make the signing key
```
