-- 117: notes can be arranged by hand, like in Google Keep. The place of a note is one number (bigger = higher up);
-- empty means "by when it was made" (its time in seconds), so new notes go on top and moving a note changes only that
-- note. A new column on a table that already has its privacy rules (063, 103). Safe to run more than once.
alter table public.mini_notes add column if not exists position double precision;
alter table public.mini_notes drop constraint if exists mini_notes_position_check;
alter table public.mini_notes add constraint mini_notes_position_check check (position > -1e15 and position < 1e15);  -- no NaN or infinity
