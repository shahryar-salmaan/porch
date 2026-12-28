-- 171: the owner's read-only view shows Notes, Tasks, Calendar and Wallet without a cutoff date (the owner's decision,
-- 28 December 2026). On that day no entry from before the old start (23 December) was left except the owner's own.
-- Everything else stays: owner role only, a written reason, each opening logged first, Streaks never.
-- Safe to re-run.
update porch_private.view_mini_start set starts_at = '2026-12-01 00:00:00+06' where starts_at > '2026-12-01 00:00:00+06';
