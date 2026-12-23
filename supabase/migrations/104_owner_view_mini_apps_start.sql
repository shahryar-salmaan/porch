-- 104: no waiting until 30 December. The owner's read-only view shows Notes, Tasks, Calendar and Wallet entries
-- added from the moment this first runs. Older entries stay private, as the Terms say.
-- APPLY THIS ONLY AFTER the banner about the new Terms is up in the app.
-- Safe to re-run: running it again never moves the start.
update porch_private.view_mini_start set starts_at = now() where starts_at > now();
