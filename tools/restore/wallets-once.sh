#!/usr/bin/env bash
# One time, 28 December 2026: puts back 6 Wallet accounts and 1 entry that were deleted straight from the database.
# All or nothing. Prints only numbers: this repository's logs are public.
set -euo pipefail
: "${DUMP:?}" "${DATABASE_URL:?}"
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
rows() { ${PG_RESTORE:-pg_restore} --data-only --schema=public --table="$1" -f - < "$DUMP" | sed -n "/^COPY public\.$1 (/,/^\\\\\.\$/p" | sed "1s/^COPY public\.$1 /COPY back_$1 /"; }
{
  cat <<'Q'
begin;
set local lock_timeout = '5s';
create temp table back_wallet_accounts (like public.wallet_accounts) on commit drop;
create temp table back_wallet_entries (like public.wallet_entries) on commit drop;
Q
  rows wallet_accounts; rows wallet_entries
  cat <<'Q'
-- the cutoff first: these rows were written while the privacy page said staff can't read them
update porch_private.view_mini_start set starts_at = '2026-12-23 05:35:37.501635+00';
do $$ declare a int; e int; begin
  delete from back_wallet_accounts b where exists (select 1 from public.wallet_accounts w where w.id = b.id)
    or b.created_at >= '2026-12-23 05:35:37.501635+00' or not exists (select 1 from public.profiles p where p.id = b.profile_id);
  delete from back_wallet_entries b where exists (select 1 from public.wallet_entries w where w.id = b.id)
    or not exists (select 1 from back_wallet_accounts x where x.id in (b.account_id, b.to_account_id));
  insert into public.wallet_accounts select * from back_wallet_accounts;  get diagnostics a = row_count;
  insert into public.wallet_entries select * from back_wallet_entries;    get diagnostics e = row_count;
  if a <> 6 or e <> 1 then raise exception 'found % accounts and % entries, nothing changed', a, e; end if;
end $$;
commit;
Q
} > "$work/all.sql"
if ${PSQL:-psql} "$DATABASE_URL" -X -q -v ON_ERROR_STOP=1 < "$work/all.sql" > /dev/null 2> "$work/log"; then echo "Back: 6 accounts and 1 entry."
else echo "Nothing was changed."; grep -oE 'found [0-9]+ accounts and [0-9]+ entries' "$work/log" || grep -oE 'ERROR: +[a-z ]{4,60}' "$work/log" | head -2 || true; exit 1; fi
