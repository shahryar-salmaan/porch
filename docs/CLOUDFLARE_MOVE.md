# Moving files to Cloudflare: where we are

**The helper and the database rules are live since 25 December 2026** (updates 134 and 135). The apps' part was taken out the same day,
while the crash of 1.0.209 was looked for (it had nothing to do with it), and is back in the version after 1.0.213.
New files are saved at Cloudflare and at Supabase.
Delete this page when the move is done.

## What is written
- `cloudflare/photos.js`: the helper now also saves, opens, copies and deletes files. It asks the database each time.
- `supabase/migrations/134_files_at_cloudflare.sql`: the rules (`file_add`, `file_open`, `file_remove`, `my_files`) and limits (300 MB a day each, 9 GB in all).
- Android `FileHost.kt`, website `src/lib/fileHost.js` and `files.js`: use the helper; Supabase when it can't answer.
- `tools/copy-files.sh` with the workflow "Copy files to Cloudflare": copies old files and compares them. Deletes nothing.
- The backup also takes the files at Cloudflare. Privacy page, `CLAUDE.md`, `BACKUP.md` and `cloudflare/README.md` are updated.

## Checks
- Database tests: all passed. Website: builds, 133 tests passed, only the 4 old lint errors.
- Android: all tests passed (run again after the pause).
- `tools/copy-files.sh` and the new part of `tools/backup.sh`: tried with made-up folders, both right.
- Opening a chat file is cheap on the live database (indexes find the message).
- The real helper refuses what it should (no sign-in, false links, private files).

## Next, in this order
1. Done: scripts tried, change read again.
2. Done: update 134 is live, merged.
3. Done: the new `photos.js` is in the helper.
4. Done: a photo and a voice message were sent after 1.0.214 came out, and both were saved at Cloudflare and at Supabase.
5. Done: the backup works (database, files at Supabase, files at Cloudflare).
6. Done, 25 December 2026: all 1,128 older files (photos, chat files, bot pictures) are at Cloudflare too, same number, sizes and kinds.
7. When nearly everyone has the new app: `ALSO_AT_SUPABASE = false`. Old files at Supabase are deleted only after a good backup and the owner's yes.

After this: videos.
