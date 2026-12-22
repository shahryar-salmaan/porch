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

## Next, in order
| # | Feature | Why | Size |
|---|---------|-----|------|
| 1 | Birthday reminders ("Today is Rafi's birthday") | Big Facebook habit; birthday field exists | S |
| 2 | Link previews in posts and chats | Links look broken without them | M (needs an Edge Function) |
| 3 | Search inside a chat | Long chats are hard to use | S |
| 4 | Close friends list for stories | Instagram favourite | M |
| 5 | Story highlights on profiles | Keeps good stories | M |
| 6 | Muted words | Safety, less spam | S |
| 7 | Download your data | Trust, privacy law | M |
| 8 | Audio calls (PR #103 waiting) | Messenger habit | L |
| 9 | Media to Cloudflare R2, then short videos | Supabase free storage is small | L |

## Reliability and owner tools, ongoing
- Watch Supabase Reports (CPU, Realtime, storage) after each release.
- Android: chat-head unread badge shows on the wrong head (from beta testers).
- Android: online dots on avatars (web has them).
- Admin: sign-up stats per day are on Overview; add a "new accounts today" list with quick ban + clean-up.
- Turnstile captcha on web sign-up if spam returns (Supabase Auth supports it).
