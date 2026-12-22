# Porch roadmap (December 2026)

Main goal: **reliable first**, then the features people expect from Facebook, Messenger and Instagram.
Porch had about 170 people on 22 December 2026 and is growing fast.

## Already in Porch
Posts (photo galleries, quotes, reposts, audiences, edits), comments with replies and reactions,
custom reactions, stories (follow-only tray, replies, staff removal), notes, friends and follows,
private profiles, people suggestions, "For you" feed, saved posts, groups, pages, search,
notifications and phone push, chats (groups, photos, GIFs, voice messages, replies, reactions,
pins, disappearing messages, message requests, ignored chats, themes, typing, read receipts),
badges, verification, bots, staff tools with audit log, Android app with chat heads.

## Done in this round
- [x] Live updates no longer grow with (people online) x (activity) (#123)
- [x] Back returns to the same place on every web page; admin keeps its tab (#124)
- [x] Fairer sign-up limit: 3 an hour, 10 a day per network (#124)
- [x] Staff: remove all content of a spam account in one step; Users list pages (#124)
- [x] Hashtags: tap `#tag` for its posts, Trending on Search; web links in posts are clickable (#124)
- [x] Forward a text message to other chats (sending a post to a chat already existed) (#124)
- [x] Polls in posts: 2 to 4 choices, 1/3/7 days, private votes (#124)
- [x] Birthday reminders on Home: friends' birthdays today and this week, Send wishes (#124)
- [x] @mention suggestions 2.3 s → 5 ms with 5,000 profiles (#124)
- [x] Search inside a chat, tap a result to jump to it (#124)
- [x] Close friends list for stories, with a green ring (#125)
- [x] Vercel deploys only main, so previews can't use up the daily limit (#125)
- [x] Muted words: posts and comments with them are folded away
- [x] Story highlights on profiles (website and app)
- [x] Android chat heads: the unread count always on the right person
- [x] Android online dots on the Friends list and profiles
- [x] Download your data (website and app): reads every page instead of stopping at 1000 rows; adds follows, stories, notes, saved posts, reactions and more
- [x] GitHub's web check runs every web test; new test catches components used without an import (#125)

## Next, in order
| # | Feature | Why | Size |
|---|---------|-----|------|
| 1 | Link previews in posts and chats: server part done (migration 062, `supabase/functions/link-preview`), not yet shown in the app or website | Links look broken without them | S |
| 2 | Audio calls (PR #103 waiting) | Messenger habit | L |
| 3 | Media to Cloudflare R2, then short videos | Supabase free storage is small | L |

## Reliability and owner tools, ongoing
- Watch Supabase Reports (CPU, Realtime, storage) after each release.
- Android: chat-head unread badge shows on the wrong head (from beta testers).
- Android: online dots on avatars (web has them).
- Admin: sign-up stats per day are on Overview; add a "new accounts today" list with quick ban + clean-up.
- Turnstile captcha on web sign-up if spam returns (Supabase Auth supports it).
