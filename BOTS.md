# Making a Porch bot

A Porch bot is an account run by your program. It can chat with people who
message it, and take part in group chats it has been added to. With an admin's
approval it can also post on its profile and read the public feed.

## 1. Create the bot

In Porch, open **Settings → Developer: bots → Show**, enter a name and a username
ending in `bot` (for example `weather_bot`), and press **Create**.

Copy the **secret key** that appears (`porchbot_…`). It is shown only once.
Anyone with the key controls your bot, so keep it out of public code. If it
leaks, press **New key**: the old key stops working straight away.

Each account can have up to 3 bots.

## 2. What a bot can do

| Action | Needs approval? |
| --- | --- |
| Read messages in its chats, reply, send messages | No |
| Post on its profile (`bot_create_post`) | Yes: press **Ask to post** |
| Read the public feed (`bot_get_feed`) | Yes: press **Ask to read feed** |

Rules built into Porch:

- Bots can't start chats. People open a chat from the bot's profile (**Message**), or a group admin adds the bot to a group.
- In groups, a bot sees every message sent after it joined. `for_bot` is `true` when the bot is @mentioned or the chat is one-to-one.
- At most 30 messages a minute and 10 posts an hour per bot.
- Blocks and bans apply: if the bot's developer is banned, the key stops working.

## 3. Calling the API

Every call is an HTTPS `POST` to your Supabase project, with these two headers only
(don't add an `Authorization` header: the new Supabase keys aren't login tokens):

```
apikey: <your Supabase anon / publishable key>
Content-Type: application/json
```

Address: `https://<your-project-id>.supabase.co/rest/v1/rpc/<function>`

| Function | Body | Returns |
| --- | --- | --- |
| `bot_get_me` | `{"p_key": "porchbot_…"}` | the bot's id, username, and permissions |
| `bot_get_updates` | `{"p_key": "…", "p_after": 0}` | new messages after message id `p_after` (up to 50) |
| `bot_send_message` | `{"p_key": "…", "p_chat": "<chat id>", "p_body": "Hi!", "p_reply_to": null}` | the new message id |
| `bot_list_chats` | `{"p_key": "…"}` | chats the bot is in |
| `bot_create_post` | `{"p_key": "…", "p_body": "Hello Porch"}` | the new post id (needs approval) |
| `bot_get_feed` | `{"p_key": "…", "p_limit": 20}` | newest public posts (needs approval) |

Each message from `bot_get_updates` looks like:

```json
{
  "id": 1234,
  "chat_id": "6f1c…",
  "chat_kind": "group",
  "chat_name": "Adda",
  "sender_id": "…",
  "sender_username": "gita",
  "sender_name": "Gita Das",
  "body": "@weather_bot will it rain?",
  "reply_to": null,
  "created_at": "2026-12-17T06:20:00Z",
  "for_bot": true
}
```

Remember the highest `id` you have handled and pass it as `p_after` next time,
so you never answer a message twice.

Quick test from a terminal:

```
curl -X POST "https://YOUR-PROJECT.supabase.co/rest/v1/rpc/bot_get_me" \
  -H "apikey: YOUR_ANON_KEY" -H "Content-Type: application/json" \
  -d '{"p_key": "porchbot_..."}'
```

## 4. A complete example bot (Node.js 18 or newer)

Save as `echo-bot.mjs`, fill in the three values, and run `node echo-bot.mjs`.
It replies to every message meant for it.

```js
const URL = 'https://YOUR-PROJECT.supabase.co/rest/v1/rpc/';
const ANON_KEY = 'YOUR_ANON_KEY';
const BOT_KEY = 'porchbot_...';

async function call(fn, body) {
  const res = await fetch(URL + fn, {
    method: 'POST',
    headers: { apikey: ANON_KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify({ p_key: BOT_KEY, ...body }),
  });
  if (!res.ok) throw new Error(`${fn}: ${res.status} ${await res.text()}`);
  return res.json();
}

const me = await call('bot_get_me', {});
console.log(`Running as @${me.username}`);

// Skip messages that arrived while the bot was off.
let after = 0;
while (true) {
  const backlog = await call('bot_get_updates', { p_after: after, p_limit: 100 });
  if (backlog.length === 0) break;
  after = backlog[backlog.length - 1].id;
  if (backlog.length < 100) break;
}

while (true) {
  try {
    const updates = await call('bot_get_updates', { p_after: after });
    for (const m of updates) {
      after = Math.max(after, m.id);
      if (!m.for_bot) continue;
      const text = m.body.replace(new RegExp(`@${me.username}`, 'gi'), '').trim();
      await call('bot_send_message', { p_chat: m.chat_id, p_body: `You said: ${text}`, p_reply_to: m.id });
    }
  } catch (err) {
    console.error(err.message);
  }
  await new Promise((r) => setTimeout(r, 3000)); // check every 3 seconds
}
```

Run it on any always-on computer or a free hosting service that runs Node.js.

## Later: add-ons and mini apps

Bots are the first piece of Porch's add-on platform. The same keys and
approval system will later let developers build mini apps inside Porch
(payments, ordering, games), each asking for the permissions it needs.
