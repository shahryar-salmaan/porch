# Porch: notes for coding agents (Codex, Claude Code, others)

Read this whole file before changing anything. `CLAUDE.md` holds the same core rules.

## What Porch is
- A social app for Bangladesh first. The UI is in English by default; Bangla (`bn`) is optional and falls back to English.
- Sign-up is open to anyone 18 or older. The app is still small, and most users know the owner personally.
- The owner is a **beginner programmer**:
  - Explain changes in plain words.
  - Keep setup steps simple and numbered.
  - Always say when the owner must run SQL in the Supabase SQL editor.
- Goals:
  - Website and Android app at the same level (parity).
  - Top-notch UI/UX.
  - Long-term vision: a "super app".

## Stack
- **Web:** React 19 + Vite, plain JavaScript (no TypeScript), hash routing in `src/App.jsx`. Hosted on Vercel (`vercel.json`).
- Vercel deploys only `main` (`git.deploymentEnabled` in `vercel.json`). Previews of every branch used up the free plan's 100 deployments a day, and in Dec 2026 the live site could not update. Don't turn branch previews back on.
- **Backend:** Supabase.
  - Postgres with row level security (RLS).
  - Auth.
  - Storage, in the `photos` bucket. Photos go in folders named after the profile id.
  - Realtime.
- **Database:**
  - `supabase/schema.sql` builds the whole database once, on an empty project.
  - Every later change is a numbered file in `supabase/migrations/` (including 001–032). Each must be **safe to re-run**.
  - Test with `supabase/tests/run.sh`, which needs a local PostgreSQL. Tests are in `supabase/tests/test_core.sql` and the other `test_*.sql` files.
  - In a fresh container: run `service postgresql start`, then `su postgres -c "cd <repo>/supabase && bash tests/run.sh"`. It must end with `ALL TESTS PASSED`.
- **Android app:**
  - Native Kotlin + Jetpack Compose in `android/`, app ID `com.porch.app`. **Never change the app ID.**
  - Built and signed by GitHub Actions (`.github/workflows/android.yml`). The guide is `ANDROID.md`.
  - Check locally with `cd android && ./gradlew compileDebugKotlin testDebugUnitTest` (needs JDK 21 and the Android SDK).
  - There is no emulator in cloud sessions, so Android changes are compile-checked only.
- **Phone push:**
  - Edge Function `supabase/functions/push` (FCM), called by Database Webhooks.
  - Deployed by `.github/workflows/deploy-functions.yml`.
- **Bots:** `bot_*` SQL functions called with a secret key. The guide is `BOTS.md`. Bots chat freely, but posting and reading the feed need admin approval. Bots never start chats.
- **Staff:** roles are owner, admin, moderator and support, stored in `staff_roles`.
  - Check powers in the database with `has_perm('...')`.
  - Log staff actions with `audit(...)`.
  - The guide is `STAFF.md`.

## Commands
- `npm install`, then `npm run dev`. This needs a `.env` with `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`.
- `npm run build` checks that the web app compiles.
- `cd android && ./gradlew assembleDebug` builds the Android app.

## Rules that must never be broken
- **Security lives in the database** (RLS policies and security-definer functions), not in the app.
  - Never rely on frontend role checks for security.
  - Never weaken existing database security to make something work.
- Every new table needs RLS and policies.
- **Live updates (Supabase Realtime):** always filter to the person's own rows (`user_id=eq.<profile>`, `chat_id=in.(...)`, at most 100 values).
  - Never subscribe to a whole table. Each change is checked once per open app, so this grows with (people online) x (activity) and took the server down in December 2026.
  - Busy public tables (posts, likes, comments, profiles, presence and others) are not in the `supabase_realtime` publication (migration 052). Check for new posts with a small request instead.
- Every new function needs explicit `revoke ... from public, anon` and `grant ... to authenticated`.
- Prevent privilege escalation.
- **Profiles are separate from accounts.**
  - `profile_owners` (private) links them.
  - `me()` is the profile in use; `owns(p)` checks ownership.
  - Never expose which profiles share an account, except to admins (`linked_profiles`).
- **Private chats:**
  - Admins and moderators must not read private chats, only reported messages.
  - The one exception is the owner's investigation tool (migration 013). It is owner-only, needs a written reason every time, is logged with `audit(...)`, and is disclosed in the Terms (`src/components/Legal.jsx`). Never widen it to other roles.
  - The owner once asked for silent "log in as any user" access. It was declined, and should stay declined. The Supabase dashboard already gives the owner direct database access.
- **Secrets:**
  - Never expose the Supabase service-role key, signing keys, the Firebase JSON or other secrets.
  - The Android signing key and passwords live in GitHub Secrets. Do not generate a new signing key unless the owner asks.
  - The Firebase JSON lives only in Supabase secrets.
  - The Supabase access token lives in GitHub Secrets and must never be pasted in chat.
- **Errors:** show them with `showError` / `friendlyError` (`src/lib/feedback.jsx`, `src/lib/util.js`), never raw database text. On Android, use `Errors.message(...)` (`data/Errors.kt`).
- **Privacy:**
  - Never share activity automatically without the user's permission.
  - Do not collect passwords, private messages, screen contents or audio recordings.
  - Any new data collection must be added to the Privacy Policy in `src/components/Legal.jsx`.
- Do not silently install APKs.
- **Text:** every word shown on the website goes in `src/lib/i18n.jsx` (the `en` block; `bn` is optional).
- **Name and branding** live in `src/config.js`, `index.html`, `public/manifest.webmanifest` and `android/app/src/main/res/values/strings.xml`.
- **Marketing honesty:** never claim "nobody reads your chats" (the investigation tool exists), and only claim features that really exist.
- Never put the owner's personal details in requests to outside services.

## Git workflow used so far
- Work on a branch, open a pull request to `main`, and let the owner merge it. Never merge yourself.
- The owner merges quickly. Before adding commits to an open PR, check whether it is already merged; if it is, start a new branch from `main`.
- After an Android change, start the Android build with: Actions → "Android" workflow → Run workflow on the branch.
- In every PR description, put the SQL to run (if any) at the top.

## Main code map
- **Web** (`src/components/`):
  - `Feed.jsx` and `PostCard.jsx`: the feed and posts.
  - `Chat.jsx`: chats.
  - `Stories.jsx`: stories.
  - `People.jsx`: friends and suggestions.
  - `ActiveStrip.jsx`: the notes/active row.
  - `Admin.jsx`: the staff panel.
  - `Legal.jsx`: Terms and Privacy.
  - `Auth.jsx`: sign-in and new password.
- **Web helpers** (`src/lib/`):
  - `posts.js`: `loadPosts` calls the `feed_posts` RPC.
  - `views.js`: post-view tracking.
  - `i18n.jsx`: words.
  - `feedback.jsx`: errors and toasts.
- **Android** (`android/app/src/main/java/com/porch/app/`):
  - `data/`:
    - `Repo.kt`: all database calls.
    - `Models.kt`: data models.
    - `AppState.kt`: app state.
    - `Errors.kt`: friendly error messages.
    - `PostViews.kt`: post-view tracking.
  - `ui/home/FeedScreen.kt`: the feed.
  - `ui/people/PeopleScreens.kt`: Friends, with Requests / Friends / Suggested / Sent tabs.
  - `ui/chats/`: chats, chat bubbles and `NotesStrip.kt`.
  - `ui/auth/AuthScreen.kt`: sign-in, plus `NewPasswordScreen`.
  - `notify/`:
    - `ChatHeads.kt`: Messenger-style chat heads.
    - `BackgroundRun.kt`: battery-optimisation and auto-start prompts.

## Recent database updates (what each migration added)
- 022: post editing, reach levels (`REACH_LEVELS [0, 0.1, 0.5, 1, 2, 3]`, "Show last" below 0.25), and notices from Porch.
- 023 and 024: one "Early supporter" badge (sprout icon) for the first 100 people.
- 025: stories.
  - The tray shows only people you follow (`story_tray()`).
  - Staff can remove stories (`mod_remove_story`).
  - Story replies carry `messages.story_ref`.
- 026: people suggestions (`people_suggestions()`) and `suggestion_hides`.
- 027: For You ranking.
  - `post_views`, `usage_days`, `record_post_views`, `post_view_counts` and `admin_usage`.
  - A new `feed_posts` that ranks by engagement per viewer and boost, pushes seen posts down and limits posts per author.
- 028 (pending, depends on the owner verification work in #45) adds audited account recovery. Use the revised migration from the recovery branch only.

## Owner-assisted password recovery

- Prefer email recovery. For confirmed non-staff accounts, the web owner panel can request a one-use recovery code after recent two-factor verification and a recorded reason. Verify identity independently before issuing it. Anyone with the email and code can sign in. Share privately, never log or save the code.
- The account-help function checks authorization through staff_password_reset_target before issuing a Supabase recovery OTP. Project settings control expiration. Issuing a code leaves the existing password unchanged.
- Web and Android accept the email, code and new password in Forgot password. Use an isolated session for the change and dispose of it afterwards. Keep both policy dates in sync.
- Run node --test supabase/tests/account_help.test.mjs and the database suite. In staging use disposable accounts to test both clients, expired and reused codes, password sign-in, unchanged email recovery and the audit notice.

## Backlog ideas the owner mentioned
- Move media storage off Supabase (Cloudflare R2), because of free-plan limits.
- Show online dots on avatars in the Android app.
- Music on stories: not done, because it needs a music licence.
- Check whether the new For You feels good after a week. If not, consider making Friends the default tab.
