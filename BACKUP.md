# Porch's nightly backup

Every night at 2:37 (Bangladesh time) GitHub makes a copy of Porch: the database, photos and voice messages.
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

## Getting things back

Download the newest `database/porch-<date>.dump.gpg` from the bucket, then:

```bash
gpg -o porch.dump -d porch-2027-01-01.dump.gpg
pg_restore --list porch.dump
pg_restore --no-owner --data-only --table=posts -d "<address of a new, empty project>" porch.dump
```

Try it on a new project first, never on the live one. Photos: an rclone "crypt" remote over `porch-backup/files`, with the same password
(standard file names, no second password), then copy `now/`
(`now/cloudflare` is what was in the bucket `porch-photos`).
