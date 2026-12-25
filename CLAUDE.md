# Porch: notes for Claude Code

Porch is a social app for Bangladesh first (English UI by default), open sign-up (18+),
still small. The owner is a beginner programmer: explain changes
in plain words and keep setup steps simple.

## Stack
- React 19 + Vite, plain JavaScript (no TypeScript), hash routing in `src/App.jsx`.
- Supabase: Postgres with row level security, auth, storage (`photos` bucket), realtime.
- The whole database is `supabase/schema.sql`, written to run once on an empty project.
  For a database that already exists, write a separate migration file instead of re-running it.
- Database updates go in numbered files in `supabase/migrations/`; they must be safe to re-run.
  Test with `supabase/tests/run.sh` (local PostgreSQL).
- Android app: native Kotlin + Jetpack Compose in `android/`, app ID `com.porch.app` (never change it).
  Built and signed by GitHub Actions (`.github/workflows/android.yml`); guide in `ANDROID.md`.
- Phone push: Edge Function `supabase/functions/push` (FCM), called by Database Webhooks.
- Bots: `bot_*` SQL functions called with a secret key; guide in `BOTS.md`.

## Rules that matter
- Security lives in the database (RLS policies and security-definer functions), not the app.
  Every new table needs RLS and policies; every new function needs explicit grants.
- Profiles are separate from accounts. `profile_owners` (private) links them; `me()` is the
  profile in use and `owns(p)` checks ownership. Never expose which profiles share an account,
  except to admins (`linked_profiles`). Photos are stored in folders named after the profile id.
- Admins and moderators must not read private chats, only reported messages. The one exception is the
  owner's investigation tool (migration 013): owner role only, a written reason every time, logged with
  `audit(...)`, disclosed in the Terms (`src/components/Legal.jsx`). Never widen it to other roles.
  Migration 096 adds removing a message or reaction and seeing photos/voice messages, under the same rules. Never add editing the words of private messages or signing in as someone else.
  "See as them" (migrations 100 and 102, `src/lib/viewAs.js` and `ViewAs.kt`), for serious matters only, opens the whole app as that person, under the same rules. Requests carry `x-porch-view`; `porch_before_request()` (PostgREST pre-request hook, runs before EVERY request: keep it tiny) checks the view and makes that request read-only, so the database refuses every change. The sign-in stays the owner's. A chat's messages show only after its opening is logged. Never let it write, and keep Streaks, email and devices out of it (the privacy page promises that). Notes, Tasks, Calendar and Wallet show in it since migration 103 (the owner's decision): each opening is logged first, and only rows added after the change was announced show (start set by migration 104); never move that start back, older entries were written under a promise.
- Porch coins (migration 097) are points, not money: no buying, selling or cashing out. They move only through `send_coins` / `owner_give_coins` / `gift_post` (098, coins on a post: total public, givers shown only to the author) / `claim_welcome_coins` / `buy_shop_item` (109);
  every change is a row in `coin_ledger`, which is never edited.
  Coins sent to someone show as a card in the chat (`messages.coins`, migration 120): only `send_coins` can write it.
- Android: what you do on a post (react, repost, vote, coins, save) is told to `PostMemory`, or the heart is lost when the card leaves the screen or another screen has its own copy. Save such things with `AppState.finish`, which goes on after the screen closes.
- Coin shop (migration 109, `CoinShop.jsx` and `CoinShop.kt`): its own page, not part of Coins. Things to sell are rows in `shop_items`; how they look comes from `style` and `colors`, so a new colour of an existing style needs only a new row in a migration. Frames are drawings in `art` (migration 111), made with `supabase/tools/shop_frames.py`, so new ones need no new app; hats and ears stick out of the circle, so never cut a picture round (`Modifier.pictureTap`, not `clip(CircleShape)`). People change what they wear from their own profile (`MyStyle.kt`, `MyStyle.jsx`); collections are the `pack` column (115), and a new effect with one of the known movements needs only a drawing; a new name font needs its file in both apps; keep every category in view (no sliding row). Cover effects (121) move in one of the ways in `drawEffect` / `ShopEffect.jsx`; mix cool and neutral ones with the cute ones. Things with price 0 are free (122, the Palestine frame): no coins move and nothing goes in the ledger; keep that frame free. Drawings are downloaded once per phone or browser (123, `my_shop_light` with `ShopArt.kt` / `src/lib/shop.js`): load the shop through those, never `my_shop()`, which sends every drawing each time. Never sell the verified tick, badges or reach.
- For You (migrations 110 and 112): new posts first, then seen ones under "You're all caught up". A visit starts with `p_before = 'infinity'` and its next pages send back `ranked_at`. When a seen post may return is explained at the top of the migrations. Interested / Not interested (112) is in `feed_interest`, written only by `set_feed_interest`, private to the person; the apps ask at most twice a visit (`feedAsk.js`, `FeedCards.kt`).
- Mini apps (063, 071, 116): `PlannerLogic.kt` / `WalletLogic.kt` and `src/lib/apps/planner.js` / `wallet.js` count the same way; change both, with the same examples in both tests. The phone saves beside the screen (`persistSoon`) and sends empty things as null (`toSend`), or removed dates come back. Money of different currencies is never added together. Notes are arranged with `position` (117), kept in Trash 60 days.
- Trip alarm (`TripAlarm.kt`, `TripLogic.kt`, `TripScreen.kt`, `TripMap.kt`; Android only, a website can't ring with the screen off): works wholly on the phone. The location is never sent to our server (the privacy page promises it). `TripWatch` decides when to ring; when unsure it rings, never the other way. Its place list is `assets/places_bd.tsv`, made with `android/tools/places.py`. Bus terminals come from `android/tools/stops_bd.tsv` (checked one by one in OpenStreetMap; never guess a position).
- Android: bottom sheets use Porch's own `ModalBottomSheet` (`ui/components/SafeSheet.kt`), never Material's: an unseen sheet left open swallows every tap.
- Old phones: lists must stay cheap. `SlowPhone.yes` keeps small moving pictures still; menus and animations in a post card are built only when used; `app/src/main/baseline-prof.txt` makes the phone prepare Porch's code before it is used.
- Polls in chats (migration 107; one-to-one chats too since 128) live in `messages.poll`; votes change only through `vote_chat_poll` / `end_chat_poll`. Everyone in the chat sees who picked what (the privacy page says so); votes on polls in posts stay secret.
- Android: read server times with `parseInstant` (`data/Times.kt`), never `Instant.parse`: older phones can't read "+00:00" with it and every time was blank.
- "Active now" (migration 105): staff see totals; who is active and time in Porch (`app_time`) are for the owner only, hidden statuses included, as the privacy page says. Never widen the names to other staff.
- Verified badges (migration 127): blue (`creator`, `business`) needs a link that shows it; green (`identity`) needs an official ID; gold is `official`; `person` is the old blue badge, given no more. Migration 129 adds `figure`, `media`, `organization` and `government` (link needed; government only by the owner role); the signs are drawn in `VerifiedIcons.kt` and `src/lib/verifiedSigns.js`, the same in both. Approving a request notifies the person; giving a badge by hand doesn't. ID pictures are in the private bucket `verification-ids`: only the owner role opens them (`open_verification_id`: fresh code, logged, ten minutes), never other staff, and a request can't be decided until they are deleted. The Terms and privacy page promise all of this. Name changes bring someone back to the recheck list (`verified_list`).
- In the Terms and privacy page (`Legal.jsx`) the owner's investigation and "See as them" are called "Safety reviews": the owner wants them short, formal and calm. Never drop what a review can include, or that no notice is sent.
- Nightly backup (`backup.yml`, `tools/backup.sh`, guide `BACKUP.md`): locked with the owner's password, 30 days at Cloudflare. Never add the bucket `verification-ids` to it. A new storage bucket must be added to its list.
- Photo helper (`cloudflare/photos.js`, guide `cloudflare/README.md`): public photos are handed out by a Cloudflare Worker; the database keeps Supabase's addresses and the apps swap them when showing (`PhotoHost.kt`, `src/lib/photoHost.js`), falling back to Supabase. Only `photos` and `bot-avatars`, never private buckets. After deleting a photo call `forget`/`forgetPhotos`. Don't raise the cache time on uploads: Supabase would go on serving deleted photos.
- Staff roles (owner/admin/moderator/support) live in `staff_roles`; check powers with
  `has_perm('...')` in the database. Log staff actions with `audit(...)`. Guide in `STAFF.md`.
- Live updates (Supabase Realtime) must be filtered to the person's own rows (`user_id=eq.`, `chat_id=in.(...)`).
  Never listen to a whole table: every change is then checked once per open app (this took the server down in Dec 2026).
  Busy public tables (posts, likes, comments, profiles, presence...) are not in the `supabase_realtime` publication (migration 052).
- The server is the smallest free one and freezes when overworked (23 Dec 2026, five minutes). Requests made often must read few rows: check new ones with `explain (analyze, buffers)` as the `authenticated` role, because the privacy rules run once per row read. Never blame the internet for a slow server (`Errors.isBusy`, `ServerPace`, `err_busy`).
- Few requests per person (125): the apps ask only for what changed and only while on screen (`ChatHeads.inUse`, `whileInUse`; the live connection closes two minutes after leaving). "I'm here" and who else is come from one call, `im_here`. A push refreshes only the number it is about; likes and comments don't reload open screens (`changesScreens`). The push function gets everything from `push_message_facts` / `push_person_facts` (server only: they return phone addresses).
- Vercel deploys only `main` (`git.deploymentEnabled` in `vercel.json`). Previews of every branch used up the free plan's 100 deployments a day, and in Dec 2026 the live site could not update. Don't turn branch previews back on.
- Inside a conversation, moving (GIF) profile pictures stay still in both apps (`LocalStillPictures`, `StillPictures`): the owner's wish.
- Chat heads (`ChatHeads.kt`): four chats at most plus the logo (`MOST_HEADS`, the owner's wish); a new one replaces the one used longest ago, never the open chat. while dragged they are drawn on one clear full-screen layer (`Drag`); never move the heads' own windows with the finger, some phones do that half a second late.
- Migration 128: a chat can have up to 50 pinned messages (`message_pins`, only through `set_pin`; words in `Pins.kt` / `pinWords.js` say the same). Declining a message request is never final: `declined_requests` lists your own, Accept and `undo_decline_request` bring it back. The sender only ever sees "waiting", never that you declined or read it. Comments can have one photo (`comments.image_url`, your own folder only); deleting your comment deletes the file.
- Voice messages (migration 130): `messages.audio_wave` is the shape of the voice (48 small numbers), made and drawn the same way in `VoiceWave.kt` and `src/lib/voiceWave.js` (same examples in both tests). One shared player (`VoicePlayback`, `voicePlayback.js`) plays on while scrolling. Tap the microphone, or hold it to talk; pausing on Android closes a part and the parts are joined when sent. What you listened to is known only on the device, never tell the sender. The owner's investigation streams clips (`keep = false`), nothing is saved on the phone. Forwarding copies the clip into the other chat.
- What opens in the keyboard's place (`PlusPanel`, `StickerPanel`) reads the keyboard's height while measuring (`layout { }`), never while composing: that is one frame late and the message box jumps.
- "Seen" is told twice: at once over the chat's `typing:<chat>` channel (broadcast `seen`, no database work; `Typing.kt`, `readMarks.js`), and saved in `chat_members` as before, which is the one that counts. Never put a message's words on that channel, and tell nothing before a request is accepted.
- Location on a post is only a name, picked by search (`PlacePicker.kt`, `PlacePicker.jsx`) from the Trip alarm's place list; `TripLogic.kt` and `src/lib/places.js` search the same way. Never read the phone's position for it.
- Covers are cut to 2.7:1 when picked (`COVER_RATIO` in `PhotoCrop.kt` and `PhotoCrop.jsx`, the same in both).
- The chats list looks like Messenger's: time top right (`listTime`, same in both apps), "Seen" is their small picture on the right, the last line is always one line (`oneLine`).
- The chats list's last lines come from `chat_inbox` / `my_chats` (118: `last_sticker`, `last_sender_name`).
- @names look the same everywhere: blue words on a soft rounded patch, never underlined (`Mentions.kt`, `Mentions.jsx`, `.mention`). In chat bubbles they take the bubble's own text colour.
- Owner's quick removal (migration 131): `owner_remove_in_chat` (messages and reactions in a chat the owner is in, no reason asked) and `owner_view_as_remove` (from "See as them"). Both are logged and the person is told. The view itself stays read-only: the call is made as the owner, outside the view, and only removes. Never let it add or edit.
- A person's numbers (`owner_person_stats`, `PersonNumbers.kt` / `.jsx`): owner only; how much, never with whom. Who someone chats with most shows only inside the owner's investigation (reason, code, log), as the privacy page says.
- Typing dots (`TypingBubble`, `.typing-row`, `typing.js`): as tall as a one-line message, 8dp above and below; they join the same person's last message and take over their picture; in groups they say who. "stopped" on the `typing:<chat>` channel ends them when the box is emptied.
- Grey lines about a group (added, removed) show at once from the phone (`withEvent`, `showSoon`) and are swapped for the server's line.
- Swipe to reply goes towards the middle: right for their messages, left for your own, in both apps. Forwarded messages (132) carry `messages.forwarded`, can't be edited, and never say who wrote them first; photos are copied into the other chat.
- A message that is only a link to a Porch profile shows as a small card (`sharedProfileName` in `SendPost.kt` and `src/lib/porchLinks.js`).
- Grouped notifications ("Sam, Dip and 5 others"): each name opens its own person, "5 others" and the two pictures open the list of everyone, in both apps.
- Emoji look the same everywhere (Porch's 3D pictures). Android: files import `com.porch.app.ui.components.Text`, never Material's `Text`. Website: every JSX string passes through `src/lib/words` (set in `vite.config.js`), so nothing extra is needed. Text boxes and phone notifications can only show the device's own emoji.
- Show errors with `showError`/`friendlyError` (`src/lib/feedback.jsx`, `src/lib/util.js`), never raw database text.
- Bots chat freely; posting and reading the feed need admin approval. Bots never start chats.
- All words shown in the app go in `src/lib/i18n.jsx` (`en`; Bangla `bn` is optional and falls back to English).
- Name and branding: `src/config.js`, `index.html`, `public/manifest.webmanifest`, `android/app/src/main/res/values/strings.xml`.

## Commands
- `npm install`, then `npm run dev` (needs `.env` with `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`).
- `npm run build` to check the app compiles.
- Android: `cd android && ./gradlew assembleDebug` (needs JDK 21 and the Android SDK).
