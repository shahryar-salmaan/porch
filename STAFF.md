# Staff roles

Porch has ten staff roles, one for each kind of job. Roles belong to an **account** (so they cover all of that person's profiles).
Everything is checked by the database, not by the app, so hiding a button never gives or takes away power.

| Title | In the database | What they can do |
| --- | --- | --- |
| **Owner** | `owner` | Everything, also what is listed under "Only the owner". Only one |
| **Operations Director** | `admin` | Almost everything: bans, appeals, verified ticks, bots, staff (not other Operations Directors), email addresses, the audit log, messages to everyone |
| **Head of Trust & Safety** | `safety` | All a Trust & Safety Coordinator does, and banning for good |
| **Trust & Safety Coordinator** | `moderator` | Reports; removing posts, comments, stories and reported messages; limits; suspending up to 30 days |
| **Integrity Manager** | `reviewer` | Verified tick requests and appeals together, for a small team |
| **Verification Coordinator** | `verifier` | Verified tick requests, the recheck list, messages as Porch. Never sees ID pictures |
| **Appeals Coordinator** | `appeals` | Appeals, messages as Porch |
| **Communications Manager** | `community` | Messages to everyone, how much a post or person shows in For You, reading reports |
| **Bot Platform Manager** | `bots` | Watches over bots: what each one does, pausing it, what it may do; reading reports |
| **Support Specialist** | `support` | Looks people up, reads reports, answers problem reports |

Further down, "moderator" and "admin" mean these roles.

**Single powers (database updates 146 and 194).** The owner can give one person a power beside their role, or take one away:
Staff → tap the person → *Choose what they may do* (on the website: *What they may do*). For example a Trust & Safety Coordinator who
can't remove stories, or one who can suspend for a week at most. Changing someone's role starts again with the usual powers of
the new one. Only choosing staff comes only with the Operations Director role.

**Appeals** are a power of their own: whoever limits or suspends people doesn't see them, unless you switch it on. Nobody
answers an appeal about a decision they took themselves (except the owner).

**Only the owner**, never to be given to anyone: safety reviews of chats and "See as them", ID pictures, the government
tick, Porch's logo beside a name, giving coins, making admins, Porch's rules, correcting other people's posts, and the names of who is active or calls the most.

Rules the database enforces:

- There is only **one owner**. Nobody can change their own role, and nobody can give a role higher than their own.
- Nobody can give a power they don't have themselves.
- **Only the owner's safety reviews reach private chats; no other role can read them.** Staff only see a message when someone reports it.
- **The owner can investigate** (Admin → People → a person → "Investigate chats"). Each time asks for a written
  reason and saves it in the audit log (`chat.investigate_list`, `chat.investigate_read`). Use it only for real
  cases (scams, threats, abuse, legal requests): the Terms of Service tell users it exists and that misuse is a breach.
- **The owner can correct public things** (⋯ on a post, Edit under a comment, Staff tools on a profile, "Edit as Porch" on a group). Each edit
  needs a reason; the person gets a notice, a post keeps its old text in its history, and it goes in the audit log. Chats can't be edited.
- **Badges:** blue is for creators, public figures, businesses and anyone known for their work (founders, teachers, developers...) with a link that shows it; green (ID badge) is for anyone who sent an official ID (the owner can also give it by hand to someone whose ID they checked themselves); news and media (red), organizations (purple) and government (grey) also need a link; only the owner can give the government one; gold is for Porch's own accounts; the staff have a tick of their own like everyone, and **Porch's logo** beside it: the owner switches to Porch's page, taps **Your team** and invites them (one profile each, a staff role first); it goes by itself when they leave the staff. Every page with a tick has the same button for its own people; taking the page's tick away takes its logo from everyone. **Message** on a request opens a chat to talk first. When a request is approved, the person gets a notification. Never ask for an ID in a chat or by email.
- The owner opens an ID with an authenticator code. It is recorded, and the pictures are deleted when the owner decides.
- **Recheck:** Admin → Verification → Everyone verified ("Only to check" shows the ones left). Keep or remove each one; people get a notice when theirs is removed. Someone who changes their name comes back to the list.
- Staff can't approve their own verification request (except the owner, who has nobody above them).
- Every staff action (role changes, bans, removals, verification decisions) goes into the **audit log**.
- **Staff can't see friends-only, only-me or specific-friends posts or stories**, unless the post was reported.
- Restrictions cover every profile of that account. A staff member can't restrict someone with a role equal to or above their own.
- Founder, Early member and Bot developer badges are given automatically and can't be given by hand.
- Group admins, group moderators and page admins are separate. Being a group admin gives no staff power.

## Making yourself the owner

When you run `003_public_launch.sql` on your existing database, the account that owns the Founder profile
becomes the owner automatically, and other old admins become admins.

On a brand-new database, sign up in the app first, then run this once in Supabase **SQL Editor** (with your username):

```sql
insert into public.staff_roles (owner_id, role)
select po.owner_id, 'owner'
  from public.profile_owners po join public.profiles p on p.id = po.profile_id
 where p.username = 'yourusername'
on conflict (owner_id) do update set role = 'owner';
```

Refresh Porch: the **Admin** tab appears. Add, change or remove other staff from **Admin → Staff** on the website, or
**Settings → Staff tools → Staff** in the Android app. On both you can also open someone's profile, then their staff tools,
and change **Staff role**.

## Restrictions, For You reach and badges (database update 006)

Open someone's profile and its staff tools (website: the **staff tools** box; Android app: ⋯ → Staff tools → Limit):

- **Restrictions**: tick No messages, No comments or No posts. Put a number of days, or leave it empty to keep it until you lift it.
  Untick everything and save to lift it. The reason you write is shown to the person (update 178).
- **Appeals** (update 178): someone who is limited, suspended or banned can ask once to look again, from the line at the top of Home.
  Answer in Staff tools → Appeals. Whoever took the decision can't answer it, except the owner. "Keep it" needs a few words of answer.
- **For You reach**: Hidden, Show last, Less, Normal, More or Much more. It changes how often their posts show in For You.
  A single post can be set the same way from its ⋯ menu. "Show last" (update 022) puts the post, or all of
  the person's posts, under every normal post in For You. Hidden takes it out of For You. Neither changes
  the Following and Friends feeds, which stay in time order.
- **Message as Porch** (a power of its own since update 148; badge reviewers have it, also on a badge request): a private message to one person or page, in their
  notifications and as a phone push. They see "From Porch", not your name; it is saved in the audit log.
- **Resolved reports** stay as a record; only the owner can delete one for good (update 147).
- **Removal notices** (update 022): removing someone's post, comment or reported message sends them
  "We removed your post" with the reason you write, so write it for them to read.
- **Badges**: tap a badge to give it, tap again to take it away. Create badges in **Admin → Badges**.

## Rules (database update 066)

The limits against spam and the sign-up rules live in one place: **Admin → Rules** on the
website, or **Settings → Staff tools → Rules** in the Android app. Every staff member can see
them; only the owner can change them, and each change is written in the audit log.

- **New sign-ups open**: turn off to pause all new accounts during a spam attack. People who
  already have an account can still sign in.
- **New accounts per network** (per hour, per day): many phones in Bangladesh share one network
  address, so keep the hourly number above 1.
- **Bots**: how much each bot, and all of them together, may do; when one is paused by itself; and a switch that stops all bots at once.
- **New accounts**: for the first 24 hours (you can change this) an account gets lower limits
  for posts, comments, friend requests and messages, because spam accounts do their damage right
  after they are made. Set the hours to 0 to turn this off.
- **Everyone**: posts, comments, messages, friend requests, follows and reports, per hour or minute.

Each rule shows its default when you've changed it, so it's easy to go back.

## The owner's quick tools (database update 131)

Only the owner has these. Each removal is written in the audit log, and the person is told Porch removed something.

- **In your own chats and groups**: hold a message and tap **Remove**. To take away one reaction, open the list of
  reactions and tap the X beside the person.
- **In "See as them"**: hold a message, or use the menu of a post, comment, story or note, and tap **Remove**.
  Nothing else can be changed there.
- **On someone's profile**: a small line says how active they are and how long they were here this week. Tap it for
  more: time each day, messages, posts, comments, likes and reports.
- **Who they chat with most** is inside the investigation tool (reason and code), as the privacy page promises.
- **Dashboard**: what is waiting comes first, then today, then the top people by time, messages or posts.

## Undo, staff work, and who uses Porch (database update 151)

- **Undo** (only the owner): Admin → Audit log, tap a line, **Undo this**. It works for suspensions, bans, limits, roles and powers, badges,
  coins, rules, reach, and removed posts and comments (for 30 days; their reactions and comments don't come back). It can't undo looking at
  something, messages already sent, or things deleted for good. If something changed again since, Porch says so and does nothing.
- **What they did** (only the owner): Admin → Staff → What they did. How much each staff member did, what, and each single action.
- **Who uses Porch** (only the owner): Admin → Overview → Who uses Porch. Totals of countries, cities, gender, age, apps and more. The city is a
  guess from the internet connection.
- **Problems** (owner, admins and support, or anyone you give "Answer problem reports"): what people send in Settings → Report a problem. An
  answer reaches them as a message from Porch.

## Bots

**Staff tools → Bots** (app and website) lists every bot, the ones that need a look first: asked for something,
reported, or paused by itself. You see how much each one did today and in the last 7 days, how many chats it is in and
how many people blocked it, never what it reads or writes in chats. Only the owner and admins see who made it.

- **Pause** stops a bot at once, for an hour, a day, a week or until you resume it. Its maker sees your reason.
- A bot that goes as fast as it may in 30 minutes of one day is paused by itself for 24 hours.
- **Take back** ends its permission to post or to read the feed.
- Every pause is in the audit log and the owner can undo it.

## A bot that helps (update 203)

The owner can let one of their own bots help: Staff tools → Bots → "Helps the staff". It reads reported posts and comments that
everyone can see and can leave them, remove them, or stop that person from posting and commenting for a day. It never sees
reported messages or who reported, can't suspend or ban, and can't touch staff or official profiles. How many reports it may
answer a day is a rule (Bots → "Reports your staff bot can answer a day"). Everything it does is in the audit log under its
own name, and the owner can undo it there.

Since update 207 it also knows who is on the team, how much each person did (kinds of actions and how many, never about whom) and
what is waiting, so it can tell the owner and help the staff find their way.
