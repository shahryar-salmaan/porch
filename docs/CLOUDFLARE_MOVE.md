# Moving files to Cloudflare: where we stopped (25 December 2026)

Paused by the owner. **Nothing here is live.** The live app is 1.0.207 (update 133) and saves files at Supabase as before.
All the work is on the branch `claude/zealous-cray-nd6ebm`, not merged. Delete this page when the move is done.

## What is written
- `cloudflare/photos.js`: the helper now also saves, opens, copies and deletes files. It asks the database each time.
- `supabase/migrations/134_files_at_cloudflare.sql`: the rules (`file_add`, `file_open`, `file_remove`, `my_files`) and limits (300 MB a day each, 9 GB in all).
- Android `FileHost.kt`, website `src/lib/fileHost.js` and `files.js`: use the helper; Supabase when it can't answer.
- `tools/copy-files.sh` with the workflow "Copy files to Cloudflare": copies old files and compares them. Deletes nothing.
- The backup also takes the files at Cloudflare. Privacy page, `CLAUDE.md`, `BACKUP.md` and `cloudflare/README.md` are updated.

## Checks
- Database tests: all passed. Website: builds, 133 tests passed, only the 4 old lint errors.
- Android: it compiled and one new test failed (`FileHostTest`: it needed Robolectric). That is fixed, but **the tests were not run again**.
- `tools/copy-files.sh` and the new part of `tools/backup.sh`: **no result seen yet**.
- Not tried with the real helper, or on a real phone.

## Next, in this order
1. Run the Android tests again, and try the two scripts with made-up folders. Read the whole change once more.
2. Ask the owner for a yes: apply update 134 to the live database, then merge.
3. The owner pastes the new `photos.js` into the helper at Cloudflare (steps in `cloudflare/README.md`, "Update it"). Until then the apps go on using Supabase.
4. Send a photo and a voice message from the app and the website, and check that both open.
5. The backup: the owner finishes its secrets. The Cloudflare token must open both buckets, `porch-backup` and `porch-photos`.
6. Run "Copy files to Cloudflare", and compare.
7. When nearly everyone has the new app: `ALSO_AT_SUPABASE = false`. Old files at Supabase are deleted only after a good backup and the owner's yes.

After this: videos.
