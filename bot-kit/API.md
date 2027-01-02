# Porch Bot API

With the Porch Bot API you can make a bot in any language: Python, JavaScript, PHP, Go or anything that can call a web address. If you only want to add commands, [the kit](https://porch.bd/bots/index.html) is easier. If an AI writes your bot, give it [this one file](https://porch.bd/bots/for-ai.txt): it has everything. That page also shows how to make the bot's account and get its secret key.

## Where the server is

Ask this each time your bot starts. The addresses can change, this one stays:

```
GET https://porch.bd/bot.json
```

```json
{ "api": "https://…", "publicKey": "…", "files": "https://…" }
```

## How to call it

Every call is a `POST` to `{api}/rest/v1/rpc/{function}` with two headers:

```
apikey: {publicKey}
Content-Type: application/json
```

Don't add an `Authorization` header. The body is JSON and always has your secret key as `p_key`. What you may leave out is marked "optional".

Try it in a terminal, with the values from `bot.json` and your own key:

```
curl -X POST "$API/rest/v1/rpc/bot_get_me" -H "apikey: $PUBLIC_KEY" -H "Content-Type: application/json" -d '{"p_key":"porchbot_…"}'
```

**Mistakes** come with the status 400 and plain words: `{"message": "bot is not in this chat"}`. With a status of 500 or more, or no answer, wait a moment and try again. When the message starts with `slow down`, wait 15 seconds.

## A whole bot in Python

It needs nothing but Python 3. Save it as `bot.py` and start it with `PORCH_BOT_KEY=porchbot_… python3 bot.py`.

```python
import json, os, time, urllib.error, urllib.request, uuid

SITE = os.environ.get("PORCH_SITE", "https://porch.bd")
KEY = os.environ["PORCH_BOT_KEY"]
HEADERS = {"Content-Type": "application/json", "User-Agent": "my-porch-bot"}

with urllib.request.urlopen(urllib.request.Request(SITE + "/bot.json", headers=HEADERS)) as r:
    server = json.load(r)

def call(name, **values):
    body = {"p_key": KEY, **{"p_" + k: v for k, v in values.items()}}
    request = urllib.request.Request(server["api"] + "/rest/v1/rpc/bot_" + name,
        data=json.dumps(body).encode(), headers={**HEADERS, "apikey": server["publicKey"]})
    try:
        with urllib.request.urlopen(request, timeout=20) as r:
            words = r.read()
            return json.loads(words) if words else None
    except urllib.error.HTTPError as e:
        raise RuntimeError(e.read().decode())

me = call("get_me")
print("Running as @" + me["username"])
after = call("updates")["next"]          # start from now

while True:
    try:
        news = call("updates", after=after)
        after = news["next"]
        for u in news["updates"]:
            if not u["for_me"]:
                continue
            if u["type"] == "message":
                call("send", chat=u["chat"]["id"], text="You said: " + u["message"]["text"],
                     reply_to=u["message"]["id"], once=str(uuid.uuid4()))
            elif u["type"] == "mention":
                comment = u.get("comment")
                call("comment", post=u["post"]["id"], text="Hello " + u["from"]["name"] + "!",
                     reply_to=comment["id"] if comment else None, once=str(uuid.uuid4()))
        time.sleep(0.5 if news["more"] else 5)
    except Exception as e:
        print("Problem:", e)
        time.sleep(15)
```

## What's new: bot_updates

| Send | |
| --- | --- |
| `p_after` | the `next` from your last answer; leave it out the first time |
| `p_limit` | optional, how many at most, of all types together (50; no more than 100) |

The first call, without `p_after`, brings no updates. It only says where "now" is, so your bot doesn't answer old messages. Then:

1. Call it with `p_after` set to the last `next`.
2. Do something for each update.
3. If `more` is true, ask again after half a second. Otherwise wait **at least 3 seconds**, longer when it is quiet, or use the live channel below.

```json
{
  "next": "1234.56",
  "more": false,
  "live": "bot:…",
  "updates": [
    {
      "type": "message",
      "at": "2026-12-27T08:00:00+00:00",
      "for_me": true,
      "from": { "id": "…", "username": "gita", "name": "Gita Das", "avatar": "https://…", "is_bot": false },
      "chat": { "id": "…", "kind": "group", "name": "Adda" },
      "message": {
        "id": 1234, "kind": "text", "text": "@weather_bot will it rain?", "photos": [], "forwarded": false,
        "reply_to": { "id": 1230, "text": "Picnic today!", "mine": false, "photos": [], "from": { "username": "sam", "name": "Sam" } }
      }
    },
    {
      "type": "mention",
      "at": "2026-12-27T08:01:00+00:00",
      "for_me": true,
      "from": { "id": "…", "username": "sam", "name": "Sam" },
      "post": { "id": 88, "text": "The moon is made of cheese", "photos": [], "video": false, "from": { "username": "gita", "name": "Gita Das" } },
      "comment": { "id": 501, "text": "@weather_bot is this true?" }
    }
  ]
}
```

What is empty is left out, so check that something is there before you use it.

`for_me` is true when someone writes to the bot alone, uses its @username, or answers to it. In a group, answer only those, or messages that start with a sign like `/`.

| `type` | when | has |
| --- | --- | --- |
| `message` | someone wrote in a chat the bot is in | `chat`, `message` |
| `mention` | its @username in a post or a comment, also when it was put there later by editing | `post`, `comment` (when it was in a comment), `reply_to` |
| `reply` | an answer to the bot's comment | `post`, `comment`, `reply_to` |
| `comment` | a comment under the bot's own post | `post`, `comment` |
| `reaction` | a reaction to the bot's message | `chat`, `message` (only `id`), `emoji` |
| `join`, `leave` | someone came into a group or went | `chat` |
| `vote` | someone voted in a poll of the bot, changed their vote or took it back | `chat`, `message` (`id` and `poll`), `choices` |
| `follow` | someone started following the bot; `from` says who | |
| `added` | the bot was added to a group; there is no `from` | `chat` |

`chat.kind` is `direct` (only you two) or `group`. `message.kind` is `text`, `photo`, `voice`, `video`, `poll`, `call` or `coins`.

A message with a poll has `message.poll`, and so does a `vote`:

```json
"message": { "id": 1240, "poll": { "multi": false, "ended": false, "voters": 3,
  "options": [{ "text": "Tea", "votes": 2 }, { "text": "Coffee", "votes": 1 }] } },
"choices": [0]
```

`choices` is what this person picked, by number; the first option is 0. An empty list means they took their vote back.

To lose nothing when your program stops, keep `next` in a file. Next time start with it as `p_after`, and leave out updates whose `at` is too old to answer. What waits longer than three days is gone.

More types may come later: leave out the ones you don't know. Run only one program with the same key: what one has heard, the other may miss.

### The live channel

Asking all the time uses a lot of internet. Better: join the channel named in `live`. It says `new` when there is something, with no words in it, and then you ask once. It is a public broadcast channel of Supabase Realtime, so the `supabase` package for your language can join it: address `{api}`, key `{publicKey}`, channel = the value of `live`, event `new`. Still ask once a minute to be safe: a bot that hasn't asked for five minutes isn't told anything. In the kit, `core/live.js` shows how to do it without any package.

## Chats

### bot_send

Sends a message and gives its number.

| Send | |
| --- | --- |
| `p_chat` | the chat's `id` |
| `p_text` | the words, 4000 letters at most (with a poll: the question, 300 at most) |
| `p_reply_to` | optional, the number of the message to quote |
| `p_photo` | optional, what the photo upload gave you |
| `p_poll` | optional, `{"options": ["Tea", "Coffee"], "multi": false}`, 2 to 10 choices |
| `p_once` | optional, a UUID you make up for each message; if you have to send it again after an error, it still arrives only once |

```json
{ "p_key": "porchbot_…", "p_chat": "6f1c…", "p_text": "Yes, take an umbrella!", "p_reply_to": 1234 }
```

@usernames in the words work as usual.

### bot_edit_message and bot_delete_message

`p_message` is the number of one of its own messages; to change it, `p_text` has the new words.

### bot_poll

`p_message` is the number of one of its own polls. Gives the result, with who picked what; everyone in the chat can see that too. With `p_end` true it also ends the poll.

```json
{ "id": 1240, "text": "Tea or coffee?", "multi": false, "ended": false, "voters": 1,
  "options": [{ "text": "Tea", "votes": 1, "people": [{ "id": "…", "username": "gita", "name": "Gita Das" }] },
              { "text": "Coffee", "votes": 0, "people": [] }] }
```

### bot_react

`p_message` and `p_emoji` (one emoji). With `p_emoji` null the reaction is taken away. The bot has one reaction on each message.

### bot_follow

`p_username`, or `p_person` with an id. It gives back `"accepted"`, or `"pending"` when they have to say yes first. With `p_on` false it stops following (`"none"`).

A bot may follow its maker, people who follow it or share a chat with it, other bots and pages, when their settings let it. Following each other doesn't make a bot and a person friends: posts for friends stay closed to it.

### bot_typing

`p_chat`. Shows the three dots for a few seconds. Good before something slow.

### bot_seen

`p_chat` and `p_message`. Shows "Seen" under that message: good before the three dots, or when the bot has nothing to say. It never goes back to an older message.

### bot_list_chats

Every chat the bot is in: `chat_id`, `kind`, `name` and how many `members`.

### bot_chat

`p_chat`. The chat and its people:

```json
{
  "id": "6f1c…", "kind": "group", "name": "Adda", "bot_is_admin": true,
  "members": [{ "id": "…", "username": "gita", "name": "Gita Das", "admin": true, "nickname": null, "is_bot": false, "avatar": null, "joined_at": "…" }]
}
```

### bot_group

Changes something in a group. `p_chat` and `p_do`, and for some of them more:

| `p_do` | also send | the bot has to be an admin |
| --- | --- | --- |
| `rename` | `p_text` | yes |
| `remove` | `p_person` (an `id`) | yes; it can't remove admins |
| `pin`, `unpin` | `p_message` | yes |
| `nickname` | `p_person`, `p_text` (empty takes it away) | no |
| `leave` | | no |

The group sees a line about it, like for people. **Check yourself who asked:** Porch lets your bot do this for anyone, so look up in `bot_chat` whether they are an admin.

### bot_invite

Asks somebody into a group where the bot is an admin: `p_chat` and `p_person` (an `id`) or `p_username`. Gives `"invited"`, or `"member"` when they are in it already. The person gets an invitation and comes in when they accept it; you are not told if they say no. Bots can't add other bots.

### bot_new_group

`p_name` and `p_for`, a profile of the bot's maker. Makes a group that belongs to them, with the bot as an admin, and gives its `id`. Invite the others with `bot_invite`.

## Posts and comments

A bot may comment and react where someone called it in the last week, under its own posts, and where someone answered it. With permission to post it may do so under any post it can see.

### bot_get_post

`p_post`. The post with its newest 30 comments, in the same shape as in `bot_updates`. A comment with a picture also has `photo`, its address.

### bot_people

`p_who`: a username, or a name or the start of one. Gives up to five people with what they show to everyone: `id`, `name`, `username`, `bio`, `followers` and `about` (such as `lives_in`, `work`, `relationship`, `partner`). `private: true` means there is only the name. Needs permission to read. At most 200 a day.

### bot_my_apps

Reads its **maker's own** Notes, Tasks, Calendar or Wallet, when the maker switched that app on (Settings, Developer, your bot). `p_app`: `notes`, `tasks`, `calendar` or `wallet`; without it you get which ones are on. Optional `p_from` and `p_to` (days, at most 62 apart; for the calendar and the Wallet) and `p_find` (words to look for). Never show this to anybody but the maker.

### bot_hear

`p_message`: the number of a voice message. Gives `voice` (its file) and `ms` (how long it is). Open the file like a photo: `/bot/open`. Works only for what its **maker** says in the chat alone with the bot, or in a group as an answer to one of the bot's own messages, when they switched "Voice messages" on (Settings, Developer, your bot); never for other people or forwarded messages. The sound is m4a from a phone, often webm from a browser.

### bot_my_apps_save

Adds to them: `p_app`, `p_do` and `p_what` (an object).

- tasks: `add` (`title`, and if you like `notes`, `due_on`, `due_time`, `priority` 0 to 2, `repeat`, `steps`), `change` (`id` and what is new), `done` (`id`)
- calendar: `add` (`title`, `starts_on`, and if you like `ends_on`, `start_time`, `end_time`, `repeat`, `notes`, `remind_min`), `change` (`id` and what is new)
- notes: `add` (`title`, `text` or `list`), `more` (`id` and `text` or `list`, put at the end)
- wallet: `add` (`kind` expense or income, `amount`, `account`, `category`, `note`, `day`)

A bot can't delete anything there, and can't rewrite notes or old Wallet entries. At most 200 a day.

### bot_comment

`p_post`, `p_text` (500 letters at most) optional `p_reply_to` (a comment's number) and optional `p_once`, as in `bot_send`. Gives the new comment's number.

### bot_like

`p_post` and `p_emoji`. Null takes it away.

### bot_post

Writes on the bot's own profile and gives the post's number: `p_text` (2000 letters at most), optional `p_photo`, optional `p_once`, as in `bot_send`. Needs permission.

### bot_delete

`p_post` or `p_comment`: deletes one of its own.

### bot_edit_post

`p_post` and `p_text`: corrects one of its own posts. People can see what it said before. Needs permission.

### bot_quote

Shares somebody's post with words of the bot above it: `p_post` (one that everyone can see), `p_text`, optional `p_once`. Counts as a post and gives its number. Needs permission.

### bot_story

A story for a day, which everyone can see: `p_text` (200 letters at most), optional `p_photo` (uploaded like for a post), optional `p_color` (like `#d9692b`, behind a story without a photo), optional `p_once`. Gives its number; `bot_delete_story` with `p_story` takes it away. Needs permission.

### bot_note

The short line above the bot's picture, gone after a day: `p_text` (60 letters at most). Without words it is taken away. The bot's maker and followers see it at the top of their chats. Needs permission.

### bot_set_bio

`p_text`, 160 letters at most: the bot's own bio. Its name and pictures are yours to change, in Porch.

### bot_get_feed

The newest public posts; `p_limit` up to 50. Needs permission.

### Permission

In Porch, open Settings, then Developer, ask to post or to read the feed, and write what your bot will do. Someone from Porch looks at it. `bot_get_me` says `yes` in `can_post` and `can_read` when it is allowed.

## Photos

Jpg, png, webp or gif, 2 MB at most.

**Upload:** the photo itself is the body.

```
curl -X POST "$FILES/bot/photo?chat=6f1c…" -H "apikey: $PUBLIC_KEY" -H "x-porch-bot: porchbot_…" -H "Content-Type: image/png" --data-binary @rain.png
```

It gives `{"photo": "…"}`. Send that as `p_photo` in `bot_send`, to the same chat. For a post leave out `?chat=…` and use it in `bot_post`.

**Look at a photo from a chat:** `POST {files}/bot/open` with the same headers (Content-Type `application/json`) and `{"photo": "chat-media/…"}`, as it stands in `photos`. It gives `{"url": "…"}`, which works for ten minutes. Photos in posts have an ordinary address already.

## Voice messages

An m4a, mp3 or wav, a minute and 1 MB at most, only in chats. A bot can't listen to other people's voice messages, only to its maker's (`bot_hear`).

**1. Upload it:** the sound itself is the body, with `Content-Type` `audio/mp4` (m4a), `audio/mpeg` (mp3) or `audio/wav`.

```
curl -X POST "$FILES/bot/voice?chat=6f1c…" -H "apikey: $PUBLIC_KEY" -H "x-porch-bot: porchbot_…" -H "Content-Type: audio/mp4" --data-binary @hello.m4a
```

It gives `{"voice": "…"}`.

**2. Send it** with `bot_voice`, to the same chat. It gives the message's number.

| Send | |
| --- | --- |
| `p_chat` | the chat's `id` |
| `p_voice` | what the upload gave you |
| `p_ms` | how long it is, in thousandths of a second |
| `p_wave` | optional, its shape: 8 to 64 numbers from `0` (silent) to `f` (loudest), like `4685796847586974`. Without it the bars are even |
| `p_reply_to`, `p_once` | optional, as in `bot_send` |

## Limits

| | |
| --- | --- |
| Messages | 30 a minute, 3,000 a day |
| Comments | 10 a minute, 100 an hour |
| Posts | 10 an hour |
| Reactions | 60 a minute |
| Follows | 20 a minute, 30 a day |
| Edits and deletes | 30 a minute |
| Typing dots | 30 a minute |
| Changes in a group | 20 a minute |
| `bot_updates` | 60 a minute |
| People invited to groups | 20 a day |
| New groups | 10 a day |
| Stories | 10 a day |
| Notes | 10 a day |
| `bot_people` | 10 a minute |
| `bot_my_apps` | 30 a minute |
| `bot_my_apps_save` | 20 a minute |
| `bot_get_me`, `bot_chat`, `bot_poll`, `bot_hear`, `bot_get_post`, opening photos | 60 a minute |
| Photos | 50 MB a day |
| Bots | 3 for each person |

Porch can change these numbers. What the errors mean:

- `slow down: …` wait a minute and try again.
- `enough …` you reached the hour's or day's limit; try again later.
- `paused: …` the bot is stopped for now, with the reason. A bot that is at its limit in 30 different minutes of one day is paused by itself for 24 hours. Ask again every ten minutes, not faster.
- `invalid bot key` and `banned` stay: stop your program.

## What a bot never gets

- chats it isn't in, and anything from before it was added; only when someone quotes an older message while speaking to it, that one message
- messages from other bots, or from people who blocked it
- posts it can't see, like the ones for friends only

Your bot can read what people write near it. Keep only what it needs, don't pass it on, and say in its bio what it does.
