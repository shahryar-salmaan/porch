# Porch's nightly backup

Every night, at about 2:37 (Bangladesh time) or some hours later, GitHub makes a copy of Porch: the database, photos and voice messages. GitHub is often late, so it gets five tries a night; once one has worked, the others stop by themselves.
The copy is locked with a password before it leaves, and is kept at Cloudflare (a different company from Supabase) for 30 days.
ID pictures sent for the green badge are never copied, because we promise to delete them.

## Set it up once (about 15 minutes)

**1. Cloudflare**
1. Make a free account at https://dash.cloudflare.com/sign-up and turn on two-step sign-in (Profile → Authentication).
2. Open **R2 Object Storage** and finish the sign-up there. It asks for your card. The first 10 GB are free; Porch needs less than 1 GB now.
3. **Create bucket**. Name: `porch-backup`. Leave public access off.
4. In R2, open **Manage API tokens** → **Create API token**. Permission: **Object Read & Write**, only for the two buckets `porch-backup` and `porch-photos`. Keep the page open: it shows the keys once.

**2. Supabase**
1. Press **Connect** at the top of the project, and copy the **Session pooler** address (port 5432). Put your database password in it, in place of `[YOUR-PASSWORD]`.
2. **Storage → S3**: turn it on, and make a new access key.

**3. A backup password**
Make a long one (30 letters or more) and keep it in your password manager **and** on paper.
Without it nobody can open the backups, not even you.

**4. GitHub**
In the repository: **Settings → Secrets and variables → Actions → New repository secret**. Add each of these. Never send them in a chat.

| Name | What to put in |
|---|---|
| `BACKUP_DATABASE_URL` | the Session pooler address with your password |
| `BACKUP_PASSWORD` | the backup password |
| `R2_ACCOUNT_ID` | the letters before `.r2.cloudflarestorage.com` in Cloudflare |
| `R2_ACCESS_KEY_ID` | from the Cloudflare token page |
| `R2_SECRET_ACCESS_KEY` | from the Cloudflare token page |
| `STORAGE_ACCESS_KEY_ID` | from Supabase, Storage → S3 |
| `STORAGE_SECRET_ACCESS_KEY` | from Supabase, Storage → S3 |

(`SUPABASE_PROJECT_REF` is there already.)

**5. Try it**
**Actions → Nightly backup → Run workflow**. Both parts should turn green. After that it runs by itself. GitHub emails you if a night fails.
GitHub turns off nightly jobs in a public repository after 60 days without any change to the code. It emails you first; press **Enable** if that happens.

Videos are not in the backup: each one is deleted by itself after some weeks anyway. Their cover pictures are.

## Is the backup any good?

Every night, right after saving, GitHub also practises the worst day (`tools/restore-check.sh`): it takes the newest backup from
Cloudflare, puts it into an empty database without internet, and checks that every table, row, rule and permission is back, that people could
sign in, and that chats and the feed open. The practice copy is thrown away. Porch itself is never touched. If it fails, GitHub emails you.

## Getting things back

Download the newest `database/porch-<date>.dump.gpg` from the bucket and unlock it:

```bash
gpg -o porch.dump -d porch-2027-01-01.dump.gpg
```

**A few lost things** (say, one table): put them in a new, empty project first and copy from there. Never restore straight into the live one.

```bash
pg_restore --no-owner --data-only --table=posts -d "<address of a new, empty project>" porch.dump
```

**Everything, on a new server** (one with Supabase's own Postgres, as its main user `supabase_admin`). In this order:
1. `tools/restore/before.sql`: gets the empty database ready.
2. `pg_restore --no-owner -d "<address>" porch.dump`
3. `tools/restore/after.sql`: what a backup doesn't hold (the clock jobs, live updates, time limits).

Not in the backup, to be set again by hand: sign-in settings (email, Google), the three edge functions and their secrets, the phone notification webhooks.

**Photos and voice messages:** an rclone "crypt" remote over `porch-backup/files`, with the same password
(standard file names, no second password), then copy `now/` (`now/cloudflare` is what was in the bucket `porch-photos`).
