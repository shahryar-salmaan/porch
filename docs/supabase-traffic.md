# What Porch downloads

The counts cover 21–26 December 2026 across versions and both clients. The table describes the updated clients. Sizes are uncompressed response bodies in decimal KB. The five sample sizes come from one busy account. Other sizes are rough estimates from the selected fields, excluding headers, uploads and media.

| Request | Six days | Android | Website | Approx. KB |
|---|---:|---|---|---:|
| `my_chats` | 104,529 | Older clients. Current Android uses the delta below | Only if the delta function is missing | 34 per full list (sample) |
| `messages` | 80,743 | Open or page 40, recent reopen gets newer rows, catch up to 100, warm up to 8 missing chats once, push catch-up | Open or page 60, reconnect up to 60. Both also search, jump and resolve replies | 28 per 50 (sample) |
| `chat_members` reads | 71,671 | Latest 100 own chat IDs on connect or membership change. Members on open, prefetch, return or group changes | Same ID list, also checked on tab return. Members on open, return or changes, mute check per browser alert | 5 per 100 IDs, 0.3–0.6 per member |
| `message_reactions` | 68,846 | Open, prefetch, return, reconnect, older history and reaction changes | Same except prefetch. Both check up to 200 IDs initially, then affected IDs | 0.09 per reaction returned, 0.002 if empty |
| `friend_lists` | 66,224 | Friends, notes, chat search, group and sharing pickers, profile and story tools. Share for 15 s unless invalidated | No RPC. App shares friendships, notes and sharing can reuse matching profile reads | 11 per list (sample) |
| `notifications` | 55,646 | Bell open and insert/delete, up to 100. Counter reads up to 100 IDs on wake, push or change | Bell open and changes, up to 100. Unread count uses HEAD. Both mark read and allow deletion | 15 per 50 (sample), 0 body for HEAD |
| `mark_delivered` | 40,345 | Incoming push and list with newer incoming activity | List mount, retry, new message, membership change or reconnect while list open | <0.1 |
| `profile_owners` | 30,664 | Session/profile reload, verification, reply fallback | Sign-in, account refresh, relevant notices and relationship changes | 1–3 per profile, variable |
| `account_settings` | 29,070 | Alongside owned profiles | Same, plus visible-tab return at most every 20 s | 0.06 |
| `my_chats_since` | 27,546 | Inbox and unread counter on open, wake and chat changes | Inbox and counter on start and chat changes. Both share the result with Send for 3 s per revision | 0.04 unchanged, roughly 0.5–1 per change, full list plus marks initially |
| `profile_badges` | 26,489 | Profile open, preview, preload and refresh | Unique IDs batched on profile, feed, people and comment loads | 0.06–0.2 per profile |
| `presence` reads | 25,579 | Last seen on inactive direct chat, recent rows in read-only view | Same, plus older database fallback | 0.1 per person |
| `feed_posts_with_photos` | 17,227 | Tab, profile, group, single post, refresh or page | Same. Home checks the newest ID every 60 s while visible before refreshing | 24 per 20 (sample) |
| `im_here` | 14,363 | Foreground, status change and every 30 s in use | Same while visible. One call also returns visible people active in the last 75 s | 0.1–0.2 per person |

## Where to check

Android reads are in `data/Repo.kt`. Triggers live in `data/AppState.kt`, `notify/PushService.kt`, `ui/chats/ChatScreens.kt`, `ui/chats/ChatReactionFeed.kt`, `ui/components/SendPost.kt` and the individual screens. On the website start with `src/App.jsx`, `src/lib/live.js`, `util.js`, `posts.js`, `useChatReactions.js`, `browserNotify.js`, `src/components/Chat.jsx` and `Notifications.jsx`.

## Savings and limits

On 50 synthetic short text messages with 13 empty fields each, omitting null fields reduced compact JSON from 24.7 to 14.5 KB. With gzip it went from about 2.18 to 2.05 KB. Empty keys compress well, so do not apply the raw percentage to billed bytes. Both clients request this format on history and notification reads. A server rejecting the format gets the original query with the same filters.

For every 1,000 duplicate friend reads avoided, expect about 11 MB less raw data. Avoiding 1,000 full bell reloads of 50 rows saves about 15 MB. Narrowing 1,000 reaction responses from 10 rows to one saves roughly 0.8 MB. On Android, 10 new messages overlapping a recent-page check save about 5.6 KB per such return. No change to file downloads.

As an illustration, if a quarter of the recorded friend reads were duplicates, a tenth of notification requests were avoidable 50-row reloads and half of reaction requests shrank from 10 rows to one, that would save about 50 MB/day uncompressed. The actual mix, compression and adoption are unknown. Migration 133 already replaced full chat downloads on current clients. Count that gain separately.

Going from 413 to 160 MB/day requires about 253 MB/day less traffic. At unchanged file and Realtime volumes (73 + 76 MB), only about 11 MB/day would remain for database traffic. Compare database, Realtime and file egress per active user over similar days after rollout. Check the share of old clients still calling `my_chats` and how many chat deltas contain no rows before projecting a monthly total.
