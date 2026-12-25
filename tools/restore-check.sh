#!/usr/bin/env bash
# Practises the worst day: puts a backup into an empty database that has no internet, and checks that Porch works there.
# Run every night after the backup (.github/workflows/backup.yml). The live database is never touched.
#   restore-check.sh <locked file>     or, without one, the newest backup in TO
# Never print names, words or whole error lines: this repository's logs are public.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${BACKUP_PASSWORD:?}"
# the same Postgres as Supabase's, this exact copy
IMAGE=supabase/postgres:17.12.0.013@sha256:1609fec2bcbc10119c7d67684ac7f8e673c32eab4abdf04e3603bb6cfe844138
box=porch-restore-$$
work=$(mktemp -d); trap 'docker rm -f "$box" >/dev/null 2>&1 || true; rm -rf "$work"' EXIT
began=$SECONDS

file=${1:-}
if [ -z "$file" ]; then
  : "${TO:?}"
  newest=$(rclone lsf "$TO/database" -q | sort | tail -1)
  [ -n "$newest" ] || { echo "There is no backup to try."; exit 1; }
  file=$work/locked; rclone copyto "$TO/database/$newest" "$file" -q
  echo "Trying $newest"
fi
printf %s "$BACKUP_PASSWORD" | gpg --batch --quiet --pinentry-mode loopback --passphrase-fd 0 --decrypt -o "$work/dump" "$file"

docker pull -q "$IMAGE" >/dev/null
docker run -d --name "$box" --network none -e POSTGRES_PASSWORD="$(head -c 18 /dev/urandom | base64 | tr -dc a-zA-Z0-9)" "$IMAGE" >/dev/null
sql() { docker exec -i "$box" psql -X -q -v ON_ERROR_STOP=1 -U supabase_admin -d postgres "$@"; }
for _ in $(seq 60); do docker exec "$box" pg_isready -q -h 127.0.0.1 -U supabase_admin 2>/dev/null && ready=yes && break; sleep 1; done
[ "${ready:-}" = yes ] || { echo "The empty database didn't start."; exit 1; }

# what went wrong, without values: only errors about parts of the database, which are in this repository anyway
errors() { grep -oE 'ERROR: .*' "$1" | sed -E '/(schema|function|extension|type|role|relation|policy|trigger|constraint|publication|language|operator) .*(does not exist|already exists)|permission denied|must be owner|tables came back|indexes are|clock jobs|lost their|nobody could|would not work|open to everyone|has Porch in it/!s/.*/another error/' | sort | uniq -c | head -15; }

sql < tools/restore/before.sql 2> "$work/log" || { echo "The empty database could not be prepared."; errors "$work/log"; exit 1; }
docker exec -i "$box" pg_restore -U supabase_admin -d postgres --no-owner < "$work/dump" 2> "$work/log" || true
if grep 'pg_restore: error:' "$work/log" | grep -qv 'ERROR:'; then echo "The backup file is damaged."; exit 1; fi
if grep -q 'ERROR:' "$work/log"; then echo "Some parts did not come back:"; errors "$work/log"; exit 1; fi
# every table must have as many rows as the backup has (before the clock jobs start, they tidy up)
docker exec -i "$box" pg_restore --data-only -f - < "$work/dump" \
  | awk '/^COPY /{t=$2; n=0; on=1; next} on&&/^\\\.$/{print t "|" n; on=0; next} on{n++}' | sort > "$work/rows"
{ while IFS='|' read -r t _; do echo "select '$t|' || count(*) from $t;"; done < "$work/rows"; } | sql -At | sort > "$work/have"
different=$(comm -23 "$work/rows" "$work/have" | wc -l)
[ -s "$work/rows" ] && [ "$different" = 0 ] || { echo "$different tables came back with another number of rows:"; comm -23 "$work/rows" "$work/have" | cut -d'|' -f1 | head; exit 1; }

sql < tools/restore/after.sql > /dev/null 2> "$work/log" || { echo "The last steps failed."; errors "$work/log"; exit 1; }

# every table, function, rule and permission must be word for word what the backup has
# (the two storage lines are about their owner at Supabase, who isn't the owner in this copy)
plain() { grep -vE '^(--|SET |SELECT pg_catalog|\\(un)?restrict |REVOKE ALL ON TABLE storage\.(buckets|objects) FROM supabase_storage_admin;$|$)' | tr -d '() ' | sort; }   # Postgres writes some brackets another way the second time
docker exec -i "$box" pg_restore --schema-only --no-owner -f - < "$work/dump" | plain > "$work/want"
docker exec "$box" pg_dump -U supabase_admin -d postgres --schema-only --no-owner --schema=public --schema=porch_private --schema=auth --schema=storage | plain > "$work/have"
different=$(diff "$work/want" "$work/have" | grep -c '^[<>]' || true)
[ -s "$work/want" ] && [ "$different" = 0 ] || { echo "$different lines of the tables, functions or permissions are not the same as in the backup."
  # permission lines only; a webhook's line has a secret in it, so of anything else just how it begins
  diff "$work/want" "$work/have" | grep '^[<>]' | sed -E '/^. (GRANT|REVOKE)[A-Za-z0-9_,.;"]*$/!s/^(.{14}).*/\1.../' | head; exit 1; }

sql < tools/restore/check.sql > /dev/null 2> "$work/log" || { echo "Everything is there, but it doesn't work:"; errors "$work/log"; exit 1; }
echo "Practice restore worked: $(wc -l < "$work/rows") tables, every row back, sign-ins, chats and feed open, privacy rules on. It took $((SECONDS - began)) seconds."
