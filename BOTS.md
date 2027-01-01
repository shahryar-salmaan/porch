# Bots

The guide for people who make bots is **`bot-kit/README.md`**. The website shows it at `/bots/index.html`
(and as `/bots/guide.md`), with the ready kit as `/bots/porch-bot.zip`. Share those, never this repository.

- `bot-kit/`: the kit. Every command is a file in `commands/`, things that happen are files in `events/`. No packages to install.
- `tools/bot-pages.mjs`: makes the page, the zip and `/bot.json` (where the server is) with every build of the website.
  Bots read `/bot.json` when they start, so after a move to another server they only need to be started again.
- The database part is migration 152: `bot_updates`, `bot_send`, `bot_comment`, `bot_group` and so on. The older
  `bot_get_updates`, `bot_send_message` and `bot_create_post` still work.
- Photos go through the file helper (`cloudflare/photos.js`, `bot/photo` and `bot/open`).
- Tests: `supabase/tests/test_porch_bots.sql`, `tests/bot-kit.test.mjs`, `tests/file-host.test.mjs`.

A bot asks for permission to post or read the feed in Settings, Developer; staff answer under Admin, Bots.
There they also see what each bot does (numbers only) and can pause it. The limits are rules (`bots.*`, Admin, Rules); `bots.on` stops all bots.
