# Make a bot for Porch

A Porch bot is an account that your own program runs.

A bot can:

- read messages in its chats and answer them, with words, photos, voice messages, polls and reactions
- answer when someone writes `@yourbot` in a group, in a post or in a comment
- help run a group: remove people, change the name, give nicknames, pin messages
- post on its own profile (after Porch says yes)

**You can't code?** You don't have to. Do parts 1 and 2 here, then go to [Make a bot with AI](https://porch.bd/bots/ai.html).

There are two ways to make one:

- The **Porch Bot Kit** is a ready bot. You add your own commands to it. Start here.
- The **Porch Bot API** is what the kit talks to. With it you can make a bot in any language, in your own way. It has [its own page](https://porch.bd/bots/api.html).

The kit does the hard part for you. Each command is one small file. You can run it on a phone (Termux), a computer or a server. It needs nothing else to install, only Node.js.

## 1. Make the bot's account

1. Open Porch, in the app or in your browser.
2. Go to **Settings**, then **Developer**, and choose to make a new bot.
3. Write a name and a username that ends in `bot`, like `weather_bot`. Press **Create**.
4. Copy the **secret key** (`porchbot_…`). It is shown only once.

> Whoever has the key controls your bot. Don't send it to anyone or show it in a screenshot. If somebody saw it, press **New key**: the old one stops working at once.

You can have three bots.

## 2. Run it

### On an Android phone (Termux)

Install **Termux** from F-Droid (the one on Google Play is different) and open it. Then copy each step, paste it in Termux (press and hold, then **Paste**) and press Enter. Wait until it is done before the next one.

**Step 1.** Get what the bot needs. This takes a few minutes. If it asks something, just press Enter.

```
pkg update -y && pkg install -y libc++ nodejs curl unzip
```

**Step 2.** Get the kit.

```
curl -O https://porch.bd/bots/porch-bot.zip && unzip porch-bot.zip
```

**Step 3.** Start your bot.

```
cd ~/porch-bot && npm start
```

It asks for your secret key once. Paste it (press and hold, then Paste) and press Enter. When you see `@weather_bot is running`, write to your bot in Porch.

**Keep it running with the screen off:** write `termux-wake-lock` before `npm start`, and in Android's settings give Termux "Unrestricted" battery use. When Termux is closed, the bot sleeps.

**Start it again later:** open Termux and do step 3 again.

**Very slow download?** Write `termux-change-repo`, choose **Mirrors in Asia**, and do step 1 again.

### On a Windows PC

**Step 1.** Open [nodejs.org](https://nodejs.org), download Node.js (the button that says **LTS**), open the file and press **Next** until it is done.

**Step 2.** Press the Windows key, write `cmd` and open **Command Prompt**. Get the kit: copy this, paste it with a right click and press Enter.

```
curl -O https://porch.bd/bots/porch-bot.zip && tar -xf porch-bot.zip
```

**Step 3.** Start your bot.

```
cd /d "%USERPROFILE%\porch-bot" && npm start
```

It asks for your secret key once. Paste it with a right click and press Enter. When you see `@weather_bot is running`, write to your bot in Porch.

**Your commands** are in the folder `porch-bot`, inside your user folder (`C:\Users\your name\porch-bot`). Open the files with Notepad or, much nicer, the free Visual Studio Code.

**Keep it running:** leave the window open and the PC awake (Settings, System, Power, **Sleep: Never**). When the window closes, the bot sleeps.

**Start it again later:** open Command Prompt and do step 3 again.

### On a Mac or Linux

**Step 1.** Install Node.js 22 or newer: on a Mac from [nodejs.org](https://nodejs.org), on Ubuntu with `sudo snap install node --classic`. The one from `apt` is often too old, and then your bot answers slowly.

**Step 2.** Open **Terminal** and get the kit.

```
cd ~ && curl -O https://porch.bd/bots/porch-bot.zip && unzip porch-bot.zip
```

**Step 3.** Start your bot. It asks for your secret key once.

```
cd ~/porch-bot && npm start
```

### On a server, day and night

Do the steps for Linux, start the bot once and give it the key. Stop it with Ctrl+C. Then `pm2` keeps it running, also after a mistake:

```
sudo npm install -g pm2 && cd ~/porch-bot && pm2 start index.js --name porch-bot && pm2 save
```

Write `pm2 startup` and do what it says, so that the bot also starts after the server restarts. `pm2 logs porch-bot` shows what the bot does. You can also give the key as `PORCH_BOT_KEY` and your username as `PORCH_OWNER`, without `config.json`.

### From your phone to a PC

Copy `config.json`, `data.json` and your own files in `commands` and `events` to the same places on the PC. Or press **New key** in Porch and give the PC the new one. Run the bot in **one place only**: two at once answer everything twice.

### What you see while it runs

```
19:04:11  Connected: messages come at once.
19:04:32  @sam in Tea group: /weather (done in 0.8 s)
19:05:10  @dip: spoke to the bot
```

It shows who used the bot and how long the answer took, never what people wrote. For no such lines, put `"logs": false` in `config.json`. To write a line of your own in a command, use `console.log('hello')`.

### When it stops for a moment

Did the bot stop, or your phone lose its internet? When it comes back within ten minutes, it answers what people wrote meanwhile. After a longer time it starts from now, so nobody gets an answer to an old message.

### Get the newest kit

Stop the bot (Ctrl+C) and get the kit again over the old one. Your key, what the bot remembers and your own files stay; only the files that came with the kit are replaced, so give your own commands their own names.

On a phone, a Mac or Linux:

```
cd ~ && curl -O https://porch.bd/bots/porch-bot.zip && unzip -o porch-bot.zip
```

On Windows:

```
cd /d "%USERPROFILE%" && curl -O https://porch.bd/bots/porch-bot.zip && tar -xf porch-bot.zip
```

## 3. Try it

- **Alone:** open the bot's profile and press **Message**. Write `/help`.
- **In a group:** an admin of the group adds the bot like any person. Then write `/help`, or `@weather_bot hello`.
- **In posts and comments:** write `@weather_bot weather Dhaka` under any public post.

To let it remove people, rename the group or pin messages, make the bot an **admin** of the group.

It comes with: help, ping, dice, choose, poll, remind, weather, group, kick, nickname, rename, pin, post, ai.

## 4. Make your own command

Make a new file in the folder `commands`, for example `commands/hello.js`:

```js
export default {
  name: 'hello',
  aliases: ['hi'],
  about: 'Says hello',
  usage: 'hello [name]',
  async run(ctx) {
    await ctx.reply(`Hello ${ctx.text || ctx.from.name}!`);
  },
};
```

Stop the bot (Ctrl+C), start it again, and write `/hello`. While you are trying things, `npm run dev` starts it again by itself each time you save.

What a command can say about itself:

| | |
| --- | --- |
| `name` | what people write (needed) |
| `aliases` | other names for it |
| `about`, `usage` | shown in `/help` |
| `who` | `'everyone'`, `'group admin'`, `'bot owner'`, or a role of your own (part 7) |
| `where` | `'any'`, `'chat'` (not in posts) or `'group'` |
| `cooldown` | seconds one person has to wait (usually 3) |
| `hidden` | `true`: not in `/help` |

What it can use:

| | |
| --- | --- |
| `ctx.text`, `ctx.args` | the words after the command, together or one by one |
| `ctx.from` | who wrote it: `id`, `username`, `name`, `avatar` |
| `ctx.chat`, `ctx.isGroup` | where; there is no `ctx.chat` in posts and comments |
| `ctx.quoted` | the message or comment they answered to: `ctx.quoted.text`, `ctx.quoted.from.name`, `ctx.quoted.id` (empty when they answered to nothing) |
| `ctx.post`, `ctx.comment` | when it was called under a post |
| `ctx.reply('Hi')` | answers them, in a chat or in the comments |
| `ctx.send('Hi')` | writes without quoting |
| `ctx.reply('Look', { photo: 'cat.jpg' })` | with a photo: a file or a web address, 2 MB at most |
| `ctx.reply('', { voice: 'hello.m4a' })` | a voice message: an m4a, mp3 or wav file or a web address, a minute and 1 MB at most. Only in chats. Mp3 and wav show the shape of the voice best. Words go in a message before it |
| `ctx.send('Tea?', { poll: ['Yes', 'No'] })` | a poll |
| `ctx.react('🔥')` | reacts to their message or post |
| `ctx.follow()`, `ctx.unfollow('sam')` | follows them, or somebody by username. It may follow you, its followers, people it shares a chat with, bots and pages |
| `ctx.typing()`, `ctx.seen()` | shows the three dots, or "Seen" under their message |
| `ctx.invite('sam')` | asks somebody into this group; the bot has to be an admin |
| `await ctx.ask('Which city?')` | asks and waits for their answer; use `answer?.text` |
| `await ctx.results(id)`, `await ctx.endPoll(id)` | how a poll of the bot stands, or ends it; `id` is what `send` gave you. Gives `voters` and `options`, each with `text`, `votes` and `people` |
| `ctx.edit(id, 'New')`, `ctx.unsend(id)` | changes or takes back its own message; `reply` and `send` give you the `id` |
| `await ctx.members()`, `await ctx.person('@sam')` | people in this chat |
| `ctx.group('remove', { person: id })` | also `'rename'` and `'nickname'` with `text`, `'pin'` and `'unpin'` with `message`, and `'leave'` |
| `await ctx.photos()` | links to the photos in their message (they work for ten minutes) |
| `ctx.store.get('x', 0)`, `ctx.store.set('x', 1)` | remembers things, also after a restart |
| `await ctx.isAdmin()`, `ctx.isOwner()`, `ctx.hasRole('helper')` | may this person do that? |
| `ctx.config` | what is in `config.json` |
| `ctx.api.call('like', { … })` | anything else from the Bot API, by its name without `bot_` |

A counter that asks something, to show two of them:

```js
export default {
  name: 'count',
  about: 'Counts up',
  where: 'chat',
  async run(ctx) {
    const answer = await ctx.ask('How many should I add?');
    const n = Number(answer?.text);
    if (!n) return ctx.send('That is not a number.');
    const total = ctx.store.set(`count:${ctx.chat.id}`, ctx.store.get(`count:${ctx.chat.id}`, 0) + n);
    return ctx.send(`We are at ${total}.`);
  },
};
```

## 5. When something happens

Files in the folder `events` run by themselves:

```js
export default {
  on: 'reaction',
  async run(ctx) {
    if (ctx.emoji === '🔥') await ctx.send(`${ctx.from.name} likes it hot!`);
  },
};
```

| `on` | when |
| --- | --- |
| `message` | any message in its chats that isn't a command |
| `talk` | someone speaks to the bot without a command |
| `mention` | `@yourbot` in a post or a comment |
| `reply` | an answer to the bot's comment |
| `comment` | a comment under the bot's own post |
| `reaction` | a reaction to the bot's message |
| `vote` | someone voted in a poll of the bot: `ctx.poll.options` says how it stands, `ctx.choices` what they picked (by number, the first is 0) |
| `follow` | someone started following the bot; there is no chat, so answer with `ctx.follow()` to follow back |
| `join`, `leave` | someone comes into a group or goes |
| `added` | the bot was added to a group |
| `ready` | the bot has just started |

When `run` gives back `true`, nothing else answers the same thing. That is how your own event can take the place of `events/talk.js`; the files go by the alphabet. In `ready` there is no `ctx.reply`, because nobody said anything yet; use `api.send(chatId, 'words')`.

## 6. A bot that talks, with AI

The kit has an AI part: fill in `ai` in `config.json` and your bot talks, remembers, lets people finish, sets reminders, and knows when an emoji is enough. You say in your own words who it is. It has [a page of its own](https://porch.bd/bots/ai.html), with free services, and a message to copy so that an AI writes new things for your bot.

## 7. Make it your own

**Its name and picture:** in Porch, open Settings, then Developer, and press **Edit profile** at your bot. Say in its bio what it does and who made it.

**The settings:** `config.json` holds the key, the sign commands start with (`prefix`; it can be `!` or `.` or a word), and `owners`. You can write settings of your own there too and read them in a command as `ctx.config.yourSetting`.

**More owners, and roles of your own:** write usernames in `config.json`, then start the bot again:

```json
"owners": ["sam", "nadia"],
"roles": { "helper": ["rafi", "mim"], "vip": ["tanvir"] }
```

A command with `who: 'helper'` is then for helpers and owners only. If somebody changes their username, change it here too. The secret key is still only yours: people with a role need no key.

**Take away what you don't want:** delete a file from `commands` or `events` and that part is gone. You can keep only your own.

**Folders:** files in folders inside `commands` work too, like `commands/games/quiz.js`.

**Packages:** `npm install name` works as in any Node.js program. Then `import` it in your command.

**Share a command:** a command is one file, so you can send it to a friend. They put it in their `commands` folder. Read a file from somebody else before you use it: it can do anything your phone or computer lets it do.

**When you make a mistake:** the bot leaves out a file with a mistake, says which one, and goes on with the rest. When a command goes wrong while running, the reason stands in the terminal, not in the chat.

## 8. Ideas to copy

Each of these is one whole file. Copy it, start the bot again, and change it as you like.

### A quiz with points: `commands/quiz.js`

```js
const QUESTIONS = [
  ['What is the capital of Bhutan?', 'thimphu'],
  ['How many legs does a spider have?', '8'],
  ['Which planet is the biggest?', 'jupiter'],
];

export default {
  name: 'quiz',
  about: 'Answer and win points',
  where: 'chat',
  async run(ctx) {
    const [question, right] = QUESTIONS[Math.floor(Math.random() * QUESTIONS.length)];
    const answer = await ctx.ask(question);
    if (!answer) return ctx.send(`Too late! It was ${right}.`);
    if (answer.text.toLowerCase() !== right) return answer.reply(`No, it was ${right}.`);
    const points = ctx.store.get('points', {});
    points[ctx.from.username] = (points[ctx.from.username] || 0) + 1;
    ctx.store.set('points', points);
    return answer.reply(`Right! Your points: ${points[ctx.from.username]}`);
  },
};
```

### Who has the most points: `commands/top.js`

```js
export default {
  name: 'top',
  about: 'The best at the quiz',
  async run(ctx) {
    const best = Object.entries(ctx.store.get('points', {})).sort((a, b) => b[1] - a[1]).slice(0, 5);
    if (!best.length) return ctx.reply('Nobody has points yet.');
    return ctx.reply(best.map(([name, n], i) => `${i + 1}. ${name}: ${n}`).join('\n'));
  },
};
```

### Answers to certain words: `events/words.js`

```js
const ANSWERS = { 'good morning': 'Good morning! ☀️', 'good night': 'Sleep well! 🌙' };

export default {
  on: 'message',
  async run(ctx) {
    const found = Object.keys(ANSWERS).find((words) => ctx.text.toLowerCase().includes(words));
    if (!found) return;
    await ctx.reply(ANSWERS[found]);
    return true;   // true: nothing else answers this message
  },
};
```

### Use the message somebody answered to: `commands/save.js`

Answer to any message with `/save`, and `/save list` shows them again:

```js
export default {
  name: 'save',
  about: 'Keeps the message you answer to',
  usage: 'save (as an answer to a message), or: save list',
  async run(ctx) {
    const kept = ctx.store.get('kept:' + ctx.from.id, []);
    if (ctx.args[0] === 'list') return ctx.reply(kept.length ? kept.join('\n') : 'Nothing saved yet.');
    if (!ctx.quoted?.text) return ctx.reply('Answer to a message with /save.');
    ctx.store.set('kept:' + ctx.from.id, [...kept, `${ctx.quoted.from.name}: ${ctx.quoted.text}`].slice(-20));
    return ctx.react('👍');
  },
};
```

### A poll that ends by itself: `commands/vote.js` and `events/vote.js`

`/vote Cinema tonight?` asks the group. When five people have answered, it ends and the bot says what won:

```js
export default {
  name: 'vote',
  about: 'Yes or no? Five answers decide',
  usage: 'vote Cinema tonight?',
  where: 'chat',
  async run(ctx) {
    if (!ctx.text) return ctx.reply('Write your question after /vote.');
    await ctx.send(ctx.text, { poll: ['Yes', 'No'] });
  },
};
```

```js
export default {
  on: 'vote',
  async run(ctx) {
    if (ctx.poll.ended || ctx.poll.voters < 5) return;
    const { options } = await ctx.endPoll();
    const best = options.reduce((a, b) => (b.votes > a.votes ? b : a));
    await ctx.send(`It's decided: ${best.text}, with ${best.votes} votes!`);
  },
};
```

### A message every morning: `commands/morning.js` and `events/morning.js`

The command turns it on in a chat:

```js
export default {
  name: 'morning',
  about: 'A message here every morning, on or off',
  who: 'group admin',
  where: 'chat',
  async run(ctx) {
    const chats = ctx.store.get('morning', []);
    const on = !chats.includes(ctx.chat.id);
    ctx.store.set('morning', on ? [...chats, ctx.chat.id] : chats.filter((id) => id !== ctx.chat.id));
    await ctx.reply(on ? 'See you every morning at 8!' : 'No more morning messages.');
  },
};
```

The event sends it:

```js
export default {
  on: 'ready',
  run({ bot, api, store }) {
    bot.daily('08:00', async () => {
      for (const chat of store.get('morning', [])) await api.send(chat, 'Good morning! What are your plans today?');
    });
  },
};
```

There is also `bot.every(30, …)` for every 30 minutes. Send such messages only where people asked for them.

### A photo from the internet: `commands/cat.js`

```js
export default {
  name: 'cat',
  about: 'A cat picture',
  where: 'chat',
  cooldown: 10,
  async run(ctx) {
    await ctx.typing();
    await ctx.reply('Meow!', { photo: 'https://cataas.com/cat?width=600' });
  },
};
```

### A bot that answers under posts: `events/called.js`

```js
export default {
  on: 'mention',
  async run(ctx) {
    await ctx.react('👀');
    const words = ctx.post.text.split(/\s+/).filter(Boolean).length;
    await ctx.reply(`This post by ${ctx.post.from.name} has ${words} words.`);
    return true;
  },
};
```

## 9. Rules

- A bot can't start a chat. People write to it first, or a group's admin adds it.
- In a group it gets every message sent after it was added, nothing from before. Keep only what your bot needs, never pass people's messages on, and say in its bio what it does.
- Bots don't hear other bots.
- Under posts it can comment only where someone called it, or under its own.
- Posting and reading the public feed need a yes from Porch: **Settings**, **Developer**, then your bot.
- At most 30 messages, 10 comments and 60 reactions a minute, 100 comments and 10 posts an hour, and 50 MB of photos and voice messages a day. The kit slows down by itself. Porch may change these numbers.
- At most 3,000 messages a day. A bot that keeps going as fast as it may for half an hour in one day is paused for 24 hours. Porch can also pause a bot; the reason stands in **Settings**, **Developer**. You don't need to do anything: the kit looks again every ten minutes and goes on when it may.
- When people block your bot, it gets nothing from them. A bot that annoys people or breaks Porch's Terms is taken away.

## If something doesn't work

| | |
| --- | --- |
| `CANNOT LINK EXECUTABLE "node"` | Termux has an old part: write `pkg install -y libc++`, then start the bot again. If it still says so, write `pkg upgrade -y` |
| `invalid bot key` | copy the key again, or make a new one, then `npm run setup` |
| `Can't reach Porch yet` | no internet; it tries again by itself |
| It doesn't answer in a group | is it still running? Was it added to the group? Try `@yourbot help` |
| `the bot is not an admin of this group` | an admin of the group has to make it one |
| `posting needs approval` | ask for it in Settings, Developer |
| It answers slowly | get the newest kit (see above). On a phone, write `termux-wake-lock` first and give Termux "Unrestricted" battery use. `node -v` should say 22 or more |
| Windows: `running scripts is disabled` | that is PowerShell; use **Command Prompt** (`cmd`), or write `node index.js` instead of `npm start` |
| Windows: `'node' is not recognized` | close Command Prompt and open it again after installing Node.js |
| `⏳` on your message | you used that command a moment ago; wait a little |
