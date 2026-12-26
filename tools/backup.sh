#!/usr/bin/env bash
# The nightly backup (.github/workflows/backup.yml, guide in BACKUP.md).
#   backup.sh database   the whole database, locked with the backup password
#   backup.sh files      photos and voice messages, locked too; only what changed is copied
# Never add the bucket "verification-ids": the privacy page promises those pictures are deleted.
# Never print a secret or a file name: this repository's logs are public.
set -euo pipefail
: "${BACKUP_PASSWORD:?}" "${TO:?}"      # TO = an rclone place, like r2:porch-backup
KEEP=30d
today=$(date -u +%F)
# what went wrong, as kinds of errors and how often: never the lines themselves, they have file names in them
why() { grep -oE 'AccessDenied|InvalidAccessKeyId|SignatureDoesNotMatch|NotImplemented|NoSuchBucket|NoSuchKey|SlowDown|TooManyRequests|InternalError|InvalidRequest|max-delete|[Tt]imeout|connection reset|corrupted on transfer|directory not found|StatusCode: [0-9]+' "$1" | sort | uniq -c | head -8; }
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT

case "${1:-}" in
database)
  : "${DATABASE_URL:?}"
  # custom format: small, and one table can be taken out of it on its own
  ${PG_DUMP:-pg_dump} --format=custom --no-owner --schema=public --schema=porch_private --schema=auth --schema=storage \
    "$DATABASE_URL" > "$work/plain" 2> "$work/log" || { echo "The database could not be copied."; sed -E 's#postgres(ql)?://[^ ]+#(address)#g' "$work/log" | tail -3; exit 1; }
  printf %s "$BACKUP_PASSWORD" | gpg --batch --yes --quiet --pinentry-mode loopback --passphrase-fd 0 --cipher-algo AES256 --symmetric -o "$work/locked" "$work/plain"
  rclone copyto "$work/locked" "$TO/database/porch-$today.dump.gpg" -q
  # get it back and open it: a backup that can't be opened is no backup
  rclone copyto "$TO/database/porch-$today.dump.gpg" "$work/back" -q
  printf %s "$BACKUP_PASSWORD" | gpg --batch --quiet --pinentry-mode loopback --passphrase-fd 0 --decrypt -o "$work/opened" "$work/back"
  cmp -s "$work/plain" "$work/opened" || { echo "The saved copy does not match."; exit 1; }
  tables=$(${PG_RESTORE:-pg_restore} --list < "$work/opened" | grep -c 'TABLE DATA')
  [ "$tables" -ge 50 ] || { echo "Only $tables tables in the copy: something is missing."; exit 1; }
  rclone delete "$TO/database" --min-age "$KEEP" -q
  echo "Database saved and checked: $tables tables, $(du -h "$work/locked" | cut -f1)."
  ;;
files)
  : "${FROM:?}"                         # FROM = an rclone place with the buckets, like porch:
  export RCLONE_CONFIG_LOCKED_TYPE=crypt RCLONE_CONFIG_LOCKED_REMOTE="$TO/files"
  RCLONE_CONFIG_LOCKED_PASSWORD=$(rclone obscure "$BACKUP_PASSWORD"); export RCLONE_CONFIG_LOCKED_PASSWORD
  # a file never changes under the same name, so its size is enough to compare (and asks far less of both sides)
  copy() { rclone sync "$@" --size-only --max-delete 500 --transfers 8 -q 2> "$work/log" || { why "$work/log"; return 1; }; }
  # New files are at Cloudflare too (cloudflare/README.md), where downloading is free: take them from there first.
  # What isn't there, or has another size, still comes from the bucket itself in "copy" below, which decides.
  near() {
    rclone lsf -R --files-only "$FROM$1" -q 2>/dev/null | sort > "$work/wanted" || return 0
    rclone lsf -R --files-only "locked:now/$1" -q 2>/dev/null | sort > "$work/have" || true
    comm -23 "$work/wanted" "$work/have" > "$work/new"
    [ -s "$work/new" ] || return 0
    rclone copy "$KEPT/$1" "locked:now/$1" --files-from-raw "$work/new" --size-only --transfers 8 -q 2>/dev/null || true
  }
  for bucket in photos voice chat-media bot-avatars problem-photos; do
    if [ -n "${KEPT:-}" ]; then near "$bucket"; fi
    # deleted files wait in "removed" for a month, then go
    copy "$FROM$bucket" "locked:now/$bucket" --backup-dir "locked:removed/$today/$bucket" \
      || { echo "$bucket could not be saved."; exit 1; }
    # get one back, open it and compare it: a backup that can't be opened is no backup
    rclone lsf -R --files-only "locked:now/$bucket" -q > "$work/list"; one=$(shuf -n 1 "$work/list")
    if [ -n "$one" ]; then
      rclone copyto "$FROM$bucket/$one" "$work/first" -q 2>/dev/null || true; rclone copyto "locked:now/$bucket/$one" "$work/second" -q 2>/dev/null || true
      [ -f "$work/first" ] && cmp -s "$work/first" "$work/second" || { echo "A saved file from $bucket does not match."; exit 1; }
    fi
    echo "$bucket saved: $(wc -l < "$work/list") files, one opened and compared."
  done
  # files kept at Cloudflare (cloudflare/README.md); "secret" is the key for links, made again by itself
  if [ -n "${KEPT:-}" ]; then
    if rclone lsf "$KEPT" --max-depth 1 >/dev/null 2>&1; then
      copy "$KEPT" "locked:now/cloudflare" --exclude 'secret/**' --exclude 'sweep/**' --exclude 'videos/**' --exclude 'chat-videos/**' --backup-dir "locked:removed/$today/cloudflare" \
        || { echo "The files at Cloudflare could not be saved."; exit 1; }
      echo "cloudflare saved: $(rclone lsf -R --files-only "locked:now/cloudflare" | wc -l) files."
    else
      echo "The backup's Cloudflare keys can't open the bucket porch-photos: make a token for both buckets (BACKUP.md)."; exit 1
    fi
  fi
  for day in $(rclone lsf --dirs-only locked:removed 2>/dev/null | tr -d /); do
    [[ "$day" < "$(date -u -d '30 days ago' +%F)" ]] && rclone purge "locked:removed/$day" -q
  done
  true
  ;;
*) echo "backup.sh database | files"; exit 2 ;;
esac
