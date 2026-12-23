-- 077: quit-streaks (the Streaks app) are private, logs belong to your own streaks, and nothing can be dated in the future.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.mini_streaks (id, profile_id, name, emoji, started_at, reason, goal_days, daily_cost)
  values ('00000000-0000-4000-8000-0000000000a1', public.me(), 'Smoking', '🚭', now() - interval '10 days', 'For my lungs', 30, 120);
insert into public.mini_streak_logs (id, profile_id, streak_id, kind, happened_at, note)
  values ('00000000-0000-4000-8000-0000000000a2', public.me(), '00000000-0000-4000-8000-0000000000a1', 'relapse', now() - interval '3 days', 'stressful day');
insert into public.mini_streak_logs (id, profile_id, streak_id, kind, happened_at, mood, urge)
  values ('00000000-0000-4000-8000-0000000000a3', public.me(), '00000000-0000-4000-8000-0000000000a1', 'checkin', now(), 4, 2);
select test.ok((select count(*) = 2 from public.mini_streak_logs), 'relapses and check-ins are saved');
select test.expect_error($$insert into public.mini_streak_logs (id, profile_id, streak_id, kind, happened_at)
  values (gen_random_uuid(), public.me(), '00000000-0000-4000-8000-0000000000a1', 'relapse', now() + interval '3 days')$$, 'streak_log_in_future');
select test.expect_error($$insert into public.mini_streak_logs (id, profile_id, streak_id, kind, happened_at, mood)
  values (gen_random_uuid(), public.me(), '00000000-0000-4000-8000-0000000000a1', 'checkin', now(), 9)$$, 'check constraint');
select test.expect_error($$insert into public.mini_streaks (id, profile_id, name, started_at) values (gen_random_uuid(), public.me(), '  ', now())$$, 'check constraint');
select test.expect_error($$delete from public.mini_streaks$$, 'permission denied');
-- tidy-up removes only old deleted rows
update public.mini_streak_logs set deleted = true where id = '00000000-0000-4000-8000-0000000000a3';
select public.mini_cleanup();
select test.ok((select count(*) = 2 from public.mini_streak_logs), 'a just-deleted log is kept for other phones to hear about');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists (select 1 from public.mini_streaks) and not exists (select 1 from public.mini_streak_logs), 'nobody else can see them');
select test.expect_error(format($$insert into public.mini_streaks (id, profile_id, name, started_at) values (gen_random_uuid(), %L, 'x', now())$$, :'p_bob'), 'row-level security');
-- nor log against someone else's streak
select test.expect_error($$insert into public.mini_streak_logs (id, profile_id, streak_id, kind, happened_at)
  values (gen_random_uuid(), public.me(), '00000000-0000-4000-8000-0000000000a1', 'relapse', now())$$, 'streak_not_yours');
reset role;
-- staff (the database owner aside) get nothing extra: only "own rows only" lets anyone in (migration 102's rule only narrows it)
select test.ok((select count(*) = 1 from pg_policies where tablename = 'mini_streaks' and permissive = 'PERMISSIVE'), 'one policy: own rows only');
rollback;
