#!/usr/bin/env bash
# Builds a throw-away local database from schema.sql + every migration,
# then runs the SQL tests. Needs a local PostgreSQL (see supabase/tests/README.md).
set -euo pipefail
cd "$(dirname "$0")/.."
DB=${DB:-porch_test}
PSQL="psql -v ON_ERROR_STOP=1 -q -X"
dropdb --if-exists "$DB" >/dev/null 2>&1 || true
createdb "$DB"
$PSQL -d "$DB" -f tests/supabase_stub.sql 2>/dev/null
$PSQL -d "$DB" -f schema.sql >/dev/null
# Old migrations, then data like a live database, then the newer migrations.
for m in migrations/00[12]_*.sql; do echo "migration: $m"; $PSQL -d "$DB" -f "$m" >/dev/null; done
$PSQL -d "$DB" -f tests/seed_legacy.sql >/dev/null
for m in migrations/*.sql; do case "$m" in migrations/00[12]_*) continue;; esac; echo "migration: $m"; $PSQL -d "$DB" -f "$m" >/dev/null 2>&1 || $PSQL -d "$DB" -f "$m"; done
# Running every migration a second time must also work (they are safe to re-run).
for m in migrations/*.sql; do $PSQL -d "$DB" -f "$m" >/dev/null 2>&1 || $PSQL -d "$DB" -f "$m"; done
echo "migrations re-run OK"
for t in tests/test_*.sql; do echo "test: $t"; $PSQL -d "$DB" -f "$t"; done
python3 tests/bot_commit_order.py "$DB"
echo "ALL TESTS PASSED"
