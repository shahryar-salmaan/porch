# Make a bot with AI

You don't need to know how to code. You say in your own words what your bot should be like, an AI service does its thinking, and another AI (Claude, ChatGPT, Gemini…) can write new things for it.

There are two ways, and you can use both:

- **A bot that talks.** The Porch Bot Kit has an AI part: fill in three lines and your bot can talk, remember, set reminders and tell the weather. Do this first.
- **A bot that does something of its own.** Ask an AI to write it. Part 4 has the message to send it, ready to copy.

## 1. Make the bot and start it

Follow parts 1 and 2 of [the guide](https://porch.bd/bots/index.html): make the bot's account in Porch, get the kit, start it once. It works on a phone, a computer or a server. When `/ping` gets an answer, come back here.

## 2. Give it a brain

The thinking is done by an AI service on the internet. You need an account there and a key. Two that have a free part (looked up in January 2027; they can change it):

- **Google AI Studio**, the easiest to start with. Get the key at [aistudio.google.com](https://aistudio.google.com), **Get API key**. In the free part Google uses what is sent to make its products better, and asks you not to send private things. You have to be 18.
- **Cloudflare Workers AI**. At [dash.cloudflare.com](https://dash.cloudflare.com), open **Workers AI**, then **Use REST API**: make a token, and copy the account ID too. 10,000 "neurons" are free each day, for short chats often a hundred answers or more. The day starts at 6 in the morning in Bangladesh.

Stop the bot (Ctrl+C), open `config.json` in the folder `porch-bot`, and fill in `ai`.

With Google:

```json
"ai": {
  "url": "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
  "key": "your key",
  "model": "the name of a model that is free, from Google's list",
  "about": "You are Mimi, a cheerful friend who loves tea and bad jokes. You write short messages."
}
```

The names of the models are on [Google's price page](https://ai.google.dev/gemini-api/docs/pricing): take one where the free column says "Free of charge" for text.

With Cloudflare, put your account ID in the address:

```json
"ai": {
  "url": "https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT_ID/ai/v1/chat/completions",
  "key": "your token",
  "model": "@cf/google/gemma-4-26b-a4b-it",
  "about": "You are Mimi, a cheerful friend who loves tea and bad jokes. You write short messages.",
  "more": { "chat_template_kwargs": { "enable_thinking": false } }
}
```

Start the bot again. It should say "The AI is on". Now just write to it, without any sign: "Hi, who are you?"

Any other service with a "chat completions" address (they often call it "OpenAI compatible") works the same way.

> A key is like a password. Never put it in a chat with an AI, in a screenshot, or in a file you share. If somebody saw it, make a new one and delete the old one.

## 3. Who is your bot?

`about` is the most important line. Say who it is, how it talks, what it loves and what it never does. Write it like you would describe a friend:

```json
"about": "You are Rafi, a calm football fan from Khulna. You are honest and a little sarcastic, never mean. You write one or two short sentences, in Banglish when people write Banglish. You use an emoji only now and then. You love old Brazil teams. You don't talk about politics."
```

What makes it feel alive:

- **Say how long.** "One or two short sentences" changes more than anything else. Without it, an AI writes essays.
- **Say how it writes**: small letters, few emojis, which language.
- **Give it a few things of its own**: what it likes, what annoys it, a habit.
- **Show it.** One or two examples of how it would answer are better than ten rules.
- **Change one thing at a time**, start it again and look.

The other things you can set under `ai`:

| | |
| --- | --- |
| `waits` | seconds it lets people finish before it answers (2). Several messages in a row get one answer |
| `remembers` | how many of the last messages in a chat it knows (20). More costs more |
| `perPerson`, `perDay` | answers a day for one person (40) and for everybody together (400), so nobody uses up your free part. You yourself are not counted |
| `hearsGroup` | `true`: when it is called in a group, it knows what was said just before. Then those words go to the AI service too, so say it in the bot's bio |
| `more` | anything extra your AI service wants to be sent |

It already knows when an emoji on a message is enough, and when to say nothing.

## 4. Let an AI write the rest

Everything an AI needs to know about Porch bots is in one file: [porch.bd/bots/for-ai.txt](https://porch.bd/bots/for-ai.txt). Copy this, write your wish at the end, and send it to Claude, ChatGPT, Gemini or any other:

```
I want to make a bot for Porch, a social app. I can't code, so explain each step in plain words, one step at a time.

First read https://porch.bd/bots/for-ai.txt completely. It is everything about the Porch Bot Kit and the Porch Bot API. If you can't open it, tell me, and I will give you the file. Don't guess how things work: use only what is in that file.

I already have the kit running in a folder called porch-bot. Give me whole files, and say exactly where each one goes. Never ask me for my secret keys: they stay in config.json.

What I want my bot to do:
```

If your AI can't open links, open the page yourself, save it, and add the file to the chat.

Wishes that work well say **who** does **what**, and **what should happen**:

- "When somebody in the group writes /birthday 4 March, remember it. Every morning at 9 say happy birthday to whoever has it today."
- "A tool for my bot's AI: when people ask about the bus to Sylhet, it looks in the file buses.txt that I write myself."
- "A word game for groups: the bot says a word, the next person needs a word that starts with its last letter. Ten seconds, then they are out."
- "When somebody votes in a poll of the bot, and everyone in the group has voted, say who won."

### When it doesn't work

Nobody's first try works. Do this:

1. Look at where the bot runs. A line with `⚠️` says what is wrong.
2. Copy that line and send it to the AI: "I see this. What now?" Look that there is no key in it.
3. Say what you did, what you expected and what happened instead.
4. After three tries that don't help, start a new chat with the message above. A long chat makes an AI forgetful.

Good habits: one wish at a time, try it, then the next. Keep a copy of the folder when something works. Ask "explain this file to me in simple words": you learn a lot that way.

## 5. Things your AI can do: tools

A command is something people write, like `/weather Dhaka`. A **tool** is something the AI does by itself, when it understands that somebody needs it: "do I need an umbrella in Sylhet?"

Each tool is one small file in the folder `tools`. The kit has four: `remember`, `forget`, `remind` and `weather`. This is a whole one, `tools/dice.js`:

```js
export default {
  name: 'dice',
  about: 'Throws a dice when somebody asks for it.',
  takes: { sides: { type: 'number', description: 'how many sides, usually 6' } },
  run(ctx, { sides = 6 }) {
    return `It shows ${1 + Math.floor(Math.random() * sides)}.`;
  },
};
```

| | |
| --- | --- |
| `name` | letters, numbers and `_` only |
| `about` | when to use it: the AI reads this, so be clear |
| `takes`, `needs` | what the AI fills in, and which of those it has to |
| `who` | `'everyone'`, `'bot owner'` or a role from `config.json`. Tools for the owner work only in the chat alone with you |
| `where` | `'any'`, `'chat'` (not in posts), `'group'` or `'alone'` |
| `run(ctx, values)` | does it, and gives back words for the AI, which then answers the person. `ctx` is the same as in commands |

So you can say to an AI: "Write me a tool for my Porch bot that…"

Another one, which looks in a list you write yourself. Put your words in `menu.txt`, and this in `tools/menu.js`:

```js
import fs from 'node:fs';

export default {
  name: 'menu',
  about: 'What our tea shop sells, and the prices. Use it for every question about the shop.',
  run: () => fs.readFileSync(new URL('../menu.txt', import.meta.url), 'utf8').slice(0, 6000),
};
```

This is the best way to make a bot that knows *your* things: an AI that doesn't know something often makes it up, and one that can look it up mostly doesn't.

And one for your own orders, `tools/post.js`. It needs the permission to post:

```js
export default {
  name: 'post',
  about: 'Writes a post on your own profile, when your owner asks for it.',
  takes: { words: { type: 'string' } },
  needs: ['words'],
  who: 'bot owner',
  async run(ctx, { words }) {
    await ctx.api.post(words);
    return 'Posted.';
  },
};
```

## 6. Keep it safe

People will try to trick your bot. That is half the fun for them. An AI can always be talked into something, so **don't trust what it says, limit what it can do**:

- Say in the tool's file who may use it (`who: 'bot owner'`). "Only listen to me" in `about` is a wish, not a lock.
- Don't give it a tool that shows secrets, opens any file, or runs any command.
- Never write a key or anything private in `about`: somebody will get it to say it.
- Don't let it remove people, delete things or write to many people by itself. Let it ask you first.
- Keep `perPerson` and `perDay`. At a service that costs money, set a limit there too.
- Read a file before you use it, or ask a second AI: "Is anything in this file dangerous?"

And be fair to people:

- Everything they write to your bot goes to the AI service. **Say so in the bot's bio**, for example: "An AI by @sam. What you write to me is read by an AI service."
- It must never say that it is a person when somebody really wants to know.
- AIs make mistakes, and say them with confidence. Not for medicine, money or law.
- It must not pretend to be a real person. [Porch's rules](https://porch.bd/#/terms) are for bots as well.

## 7. Let it run day and night

- **An old Android phone** on the charger, with Termux. Costs nothing.
- **A free bot host.** Search for "free Node.js bot hosting". Small services come and go, so keep a copy of your folder. Upload the files of the kit, choose **Node.js 22** or newer, and `index.js` as the file to start. Put the keys into the service's list of variables, not into a file:

| Variable | |
| --- | --- |
| `PORCH_BOT_KEY` | the bot's secret key |
| `PORCH_OWNER` | your own username, so that the bot knows you |
| `AI_KEY` | the key of your AI service |
| `AI_URL`, `AI_MODEL` | its address and model, if you don't have them in `config.json` |

- **A small server** of your own, from about 4 dollars a month. The guide says how.

Run it in one place only. If you keep your files on a website for code, like so many do, never put `config.json` or `data.json` there: the first has your keys, the second what people told your bot.

## 8. More ideas, when it runs well

- **Moods:** let your AI write you a tool or event that changes one line of `about` with the time of the day.
- **Photos:** `ctx.photos()` gives links to the photos in a message. Many models can look at pictures.
- **Its own voice:** a voice service makes an mp3, and `ctx.reply('', { voice: 'file.mp3' })` sends it.
- **Things to look up:** the news, exchange rates, Wikipedia, a list of your own. One tool for each.
- **Your own helper:** in Porch, **Settings**, **Developer**, your bot, you can let it use *your* Notes, Tasks, Calendar and Wallet. Then a tool like "what do I have to do today?" is a few lines. It can add, never delete.
- **Something regular:** a message every morning to those who asked for it. The guide has an example.

Made something nice? Show it to us in Porch.

## If something doesn't work

| | |
| --- | --- |
| It says only "Write /help" | `url` and `model` under `ai` are empty, or `config.json` wasn't saved. Start it again after every change |
| `config.json` can't be read | a comma or a `"` is missing. Ask an AI to look at it, **without the keys** |
| `the AI answered 401` or `403` | the key is wrong, or may not use the AI |
| `the AI answered 404` | the address or the name of the model is wrong |
| `the AI answered 429` | too many questions at once, or today's free part is used up |
| `the AI answered 400` | the model doesn't know something that is sent. Try another one, or look at `more` |
| It answers in the wrong language | say in `about` which one |
| It writes too much | say in `about`: "one or two short sentences" |
| It says "done", but nothing happened | there is no tool for that. It can only do what is in the folder `tools` |
