# Bots

The guide for people who make bots is **`bot-kit/README.md`**. The website shows it at `/bots/index.html`
(and as `/bots/guide.md`), with the ready kit as `/bots/porch-bot.zip`. Share those, never this repository.

- `bot-kit/`: the kit. Every command is a file in `commands/`, things that happen are files in `events/`. No packages to install.
- `tools/bot-pages.mjs`: makes the page, the zip and `/bot.json` (where the server is) with every build of the website.
  Bots read `/bot.json` when they start, so after a move to another server they only need to be started again.
- The database part is migration 152: `bot_updates`, `bot_send`, `bot_comment`, `bot_group` and so on. The older
  `bot_get_updates`, `bot_send_message` and `bot_create_post` still work.
- Migration 187: votes in a bot's own polls (`vote`, `bot_poll`), comments and posts that arrive once (`p_once`), being called by an edit,
  and one limit for everything in `bot_updates`. `my_bot_room` tells the apps how many more bots somebody may make.
- Migration 202: a bot invites people to groups where it is an admin (`bot_invite`: always an invitation, never straight in), starts a group for its
  maker (`bot_new_group`, the maker owns it), puts up stories, shares posts with words, corrects its own posts and writes its bio.
- Photos go through the file helper (`cloudflare/photos.js`, `bot/photo` and `bot/open`).
- Voice messages (migration 192): `bot/voice`, then `bot_voice`; a minute and 1 MB at most, the kit reads length and shape itself (`core/sound.js`).
  Bots can't listen to people's voice messages: `bot_file_open` opens photos only.
- Tests: `supabase/tests/test_porch_bots.sql`, `tests/bot-kit.test.mjs`, `tests/file-host.test.mjs`.

A bot asks for permission to post or read the feed in Settings, Developer; staff answer under Admin, Bots.
There they also see what each bot does (numbers only) and can pause it. The limits are rules (`bots.*`, Admin, Rules); `bots.on` stops all bots.
