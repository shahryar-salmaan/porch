# Porch Android app

The Android app is a real native app written in Kotlin with Jetpack Compose.
It lives in the `android/` folder and talks to the same Supabase database as the website.
GitHub builds it for you, so you don't need Android Studio.

- App ID (package name): **`com.porch.app`**. Never change it again: phones treat a new ID as a different app.
- The test build is `com.porch.app.debug` (called "Porch Debug"), so it can sit next to the real app.

> **Moving from the old app.** The old Porch app (the website inside a wrapper) had the ID
> `com.shahryar.socialapp`. The new app has a different ID, so it **installs next to the old one
> instead of replacing it**. Testers install the new app once, sign in, and then uninstall the old one.
> From then on, every new version updates in place.

---

## 1. What you need on GitHub (once)

Open your repository's **Settings → Secrets and variables → Actions** and check these secrets.

| Secret | Needed? | What it is |
| --- | --- | --- |
| `VITE_SUPABASE_URL` | yes | Supabase Project URL (you already have it for the website) |
| `VITE_SUPABASE_ANON_KEY` | yes | Supabase anon / publishable key (never the service_role key) |
| `ANDROID_KEYSTORE_BASE64` | yes | Your existing signing key. **Keep using the same one.** |
| `ANDROID_KEYSTORE_PASSWORD` | yes | Its password |
| `VITE_SITE_URL` | recommended | Your website address, for example `https://porch-yourname.vercel.app` |
| `GOOGLE_SERVICES_JSON` | for push | The whole `google-services.json` file from Firebase (step 4) |
| `RELEASES_REPO` | for updates | A **public** repository for the APKs, for example `yourname/porch-releases` (step 5) |
| `RELEASES_TOKEN` | for updates | A GitHub token that can create releases in `RELEASES_REPO` (step 5) |

If you never made a signing key, run **Actions → Make Android signing key (run once)** and follow its `READ-ME.txt`.
If you already have one, **don't make a new one**: phones refuse updates signed with a different key.
The build checks that the APK is signed with your key and stops if it isn't.

## 2. Supabase settings for the app (once)

1. Run the database updates `supabase/migrations/003_public_launch.sql`, `004_push_access.sql`, `005_chat_features.sql` and `006_social_upgrade.sql` if you haven't yet (see README). 005 adds voice messages, mute, nicknames, delete-for-me and group event lines; after running it, redeploy the `push` function so muted chats stay quiet. 006 adds post privacy (friends of friends, only me, specific friends), reactions, quotes, tags, feeling and location, the ranked For You feed, Idle and Invisible status, staff restrictions and badges.
2. In Supabase open **Authentication → URL Configuration → Redirect URLs** and add:

   ```
   porch://login
   ```

   This lets password-reset and confirmation emails open the app.

## 3. Build the app

**Test build (any time):** **Actions → Build Android app → Run workflow**.
After about 10 minutes, open the finished run and download the artifact **Porch-…**. Inside is:

- `Porch-<version>.apk`: the real app, signed with your key. Give this one to testers.

**Release for testers:** make a version tag. On your computer:

```bash
git tag -a v1.0.0 -m "First native version: new design, push notifications, chat heads"
```

```bash
git push origin v1.0.0
```

Or on GitHub: **Releases → Draft a new release → Choose a tag → type `v1.0.0` → Create new tag → Publish**.
The tag's message becomes the "What's new" text people see in the update notice.

The build then:

- gives the version a higher version number automatically (minutes since 2024), so every build can update the last one;
- adds the APK to a Release on this repository;
- and, if `RELEASES_REPO` is set, also publishes the APK plus a small `latest.json` file there. The app reads that file to tell people about updates.

Building on your own computer is optional. You need JDK 21 and the Android SDK; then, inside `android/`:

```bash
./gradlew assembleDebug
```

The APK appears at `android/app/build/outputs/apk/debug/app-debug.apk`.
Put your Supabase details in `android/local.properties` first (this file is never uploaded):

```
SUPABASE_URL=https://xxxx.supabase.co
SUPABASE_ANON_KEY=your-anon-key
SITE_URL=https://porch-yourname.vercel.app
```

## 4. Push notifications and chat heads (Firebase)

Without this, the app works but only shows news while it's open.

1. Go to [console.firebase.google.com](https://console.firebase.google.com), **Add project** (Analytics not needed).
2. **Add app → Android**, package name `com.porch.app`. Optional: add a second Android app `com.porch.app.debug`, so the test build gets push too.
3. Download `google-services.json`. On GitHub, create the secret `GOOGLE_SERVICES_JSON` and paste the whole file into it.
4. In Firebase **Project settings → Service accounts → Generate new private key**. This downloads a JSON file.
   It is a secret: never put it in the repository or the app.
5. Install the [Supabase CLI](https://supabase.com/docs/guides/cli), then in this folder run (with your project's reference ID from its URL):

   ```bash
   supabase login
   ```

   ```bash
   supabase link --project-ref YOUR-PROJECT-REF
   ```

   ```bash
   supabase secrets set PUSH_WEBHOOK_SECRET=make-up-a-long-random-text FCM_SERVICE_ACCOUNT="$(cat path/to/service-account.json | tr -d '\n')"
   ```

   ```bash
   supabase functions deploy push --no-verify-jwt
   ```

6. In Supabase open **Database → Webhooks → Create a new hook**, twice:
   - Name `push-notifications`, table `notifications`, event **Insert**, type **Supabase Edge Functions**, function `push`,
     and add an HTTP header `x-webhook-secret` with the same text you used for `PUSH_WEBHOOK_SECRET`.
     (Calls need no webhook by hand: database update 140 copies the one for messages. On a new server, run 140 again after making it.)
   - Name `push-messages`, the same, but table `messages`.
7. Build a new version (step 3). People get asked for notification permission after they sign in.

How it behaves:

- Each phone registers itself after sign-in, and unregisters on sign-out. Several phones per account are fine.
  Phones that uninstalled the app are cleaned up automatically.
- Tapping a notification opens the right chat, post or friend request.
- Messages appear as **chat heads (bubbles)** on Android 11 and newer when the person allows bubbles for Porch.
  Otherwise they show as normal notifications with **Reply** and **Mark as read**.
- People choose what they get in **Settings → Notifications**. Blocked people never trigger notifications.
- Privacy note: to show a message preview, the message text passes through Google's push service on its way to the phone.

## 5. Download page and in-app updates

Your main repository stays private. The APKs go to a separate **public** repository that holds only APKs.
Once this is set up, **every merge to `main` that changes the app** is published there automatically:

- the website's download page, `https://your-site/#/download`, always offers the newest APK;
- the app checks for a newer version (at start, at most twice a day, and in **Settings → About**),
  downloads it **inside the app**, checks its fingerprint, and opens Android's installer.
  Android always asks the person to tap **Install**; nothing installs silently.

One-time setup (about 5 minutes):

1. Create a new **public** repository named `porch-releases`. It can be empty (tick "Add a README" so it has a first commit).
2. Create a token: GitHub **Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token**.
   Repository access: **Only select repositories → porch-releases**. Permissions: **Contents: Read and write**. Nothing else.
3. In the private `porch` repository: **Settings → Secrets and variables → Actions → New repository secret**:
   `RELEASES_REPO` = `yourname/porch-releases`, and `RELEASES_TOKEN` = the token.
4. If your releases repository has a different name, also set `VITE_RELEASES_REPO` to it in Vercel
   (the website's download page reads it; the default is `shahryar-salmaan/porch-releases`).
5. Run the build once from **Actions → Build Android app → Run workflow** on `main`.

The app reads `https://github.com/yourname/porch-releases/releases/latest/download/latest.json`.
Apps installed **before** this was set up don't know that address yet, so install the first published APK by hand
from the download page; after that, updates come through the app.

**Why Android shows a warning.** Apps from outside Google Play get one warning the first time:
"install unknown apps" (allow it for your browser once) and sometimes Google Play Protect's
"unrecognised developer" screen (**More details → Install anyway**). It can't be switched off from the app.
The only full fix is publishing Porch on Google Play (a one-time $25 developer account). Updates installed
from inside the app, signed with the same key, don't show the Play Protect screen again in normal cases.

## 6. Installing on a phone

1. Open the website's download page (`#/download`) on the phone and tap **Download for Android**.
2. Open the downloaded file. If Android asks, allow your browser to **install unknown apps**.
3. Tap **Install**, then open Porch and sign in.
4. (Moving from the old app) Long-press the old Porch icon → **Uninstall**.

**Updating:** tap **Update now** in the update notice, then **Install**. Your sign-in is kept.

Google is rolling out a rule that apps from outside the Play Store must come from a registered developer,
reaching all countries during 2027. Before it reaches Bangladesh, register a free **limited distribution**
account in the Android Developer Console and register `com.porch.app` there.

## 7. Activity sharing (experimental)

**Not in the normal app for now.** Google Play Protect blocks or warns about apps that *can* ask for
usage or notification access, even if they never use it, so the feature is left out of normal builds.
To build it in, set `PORCH_ACTIVITY_SHARING=true` (a Gradle property, environment variable or line in
`android/local.properties`). The code is in `android/app/src/main/java/com/porch/app/activity/` and the extra
permissions in `android/app/src/activitySharing/AndroidManifest.xml`.

When it is built in, **Settings → Activity sharing** lets people show friends what they're doing, for example
"Listening on Spotify" or "Using Ludo King". It is **off** until they turn it on, and nothing is sent until then.

- **Music:** uses Android's media sessions. Needs the person to allow "Notification access" for Porch.
  Porch only reads which media is playing; it never reads notifications' text.
- **Apps:** uses "Usage access". This only tells Porch *which app* is open, never what is inside it.
  It can't see song titles, messages or screens.
- People pick which apps may be shared (an allowlist), see a preview before anything is sent,
  can **Stop** at any time and **Delete** what was shared.
- Only the short line ("Listening to … on Spotify") and the time are stored. It updates about every 15 minutes
  and disappears after a while.

## 8. What's in the `android/` folder

```
android/app/src/main/java/com/porch/app/
  MainActivity.kt          starts the app, handles porch:// links
  BubbleActivity.kt        the chat shown inside a chat head
  data/                    Supabase connection, all database calls, friendly errors
  ui/                      every screen: auth, home (feed), people (search, friends,
                           notifications), chats, profile, settings, theme
  notify/                  push messages, notification channels, chat heads, quick reply
  update/                  update checker
  activity/                experimental activity sharing
android/app/build.gradle.kts   app ID, version numbers, signing
android/gradle/libs.versions.toml  library versions
```

## Not tested yet

The app was built and checked on a computer (it compiles and the APKs are signed correctly),
but it has **not been run on a real phone or emulator yet**, and push has not been tried against a real
Firebase project. Please test sign-in, posting, chat, push and updates on a phone before inviting everyone.
