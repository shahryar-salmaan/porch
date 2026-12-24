-- 116: better Tasks and Calendar. Tasks can repeat and have smaller steps; events can repeat every day or every
-- working day (Sunday to Thursday) and remind you some minutes before. Only new columns on tables that already have
-- their privacy rules (063, 103), so those rules cover them too. Phones with an older app never send these columns,
-- so they never clear them. Safe to run more than once.

alter table public.mini_tasks add column if not exists repeat text not null default 'none';
alter table public.mini_tasks add column if not exists steps jsonb;
alter table public.mini_tasks drop constraint if exists mini_tasks_repeat_check;
alter table public.mini_tasks add constraint mini_tasks_repeat_check
  check (repeat in ('none', 'daily', 'weekdays', 'weekly', 'monthly', 'yearly'));
-- smaller steps: [{"t": "Buy the ticket", "d": false}, ...]
alter table public.mini_tasks drop constraint if exists mini_tasks_steps_check;
alter table public.mini_tasks add constraint mini_tasks_steps_check
  check (case when steps is null then true when jsonb_typeof(steps) <> 'array' then false
              else jsonb_array_length(steps) <= 50 and pg_column_size(steps) <= 20000 end);

alter table public.mini_events add column if not exists remind_min int;
alter table public.mini_events drop constraint if exists mini_events_remind_min_check;
alter table public.mini_events add constraint mini_events_remind_min_check check (remind_min between -1 and 10080);  -- -1: no reminder
alter table public.mini_events drop constraint if exists mini_events_repeat_check;
alter table public.mini_events add constraint mini_events_repeat_check
  check (repeat in ('none', 'daily', 'weekdays', 'weekly', 'monthly', 'yearly'));
