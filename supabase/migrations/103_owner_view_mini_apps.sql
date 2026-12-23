-- 103: the owner's read-only view can also show Notes, Tasks, Calendar and Wallet, for serious matters only.
-- APPLY THIS ONLY WHEN the new Terms are on the website and the owner has put up a banner that tells everyone.
-- It starts on 30 December 2026 (Bangladesh time), the date in the Terms and the banner, and never sooner than
-- six days after this first runs, because we promise to tell people before such a change takes effect.
--  - Only rows added from that moment on are shown. Older ones were written under the promise that nobody
--    else reads them, so they stay private. Things the person deleted aren't shown either.
--  - Each app opened is written in the audit log first; its rows can't be read before that.
--  - Only the owner, never moderators or admins; read-only, with a written reason and a fresh code (102).
--  - Streaks (what someone is quitting) is never shown.
-- Safe to re-run: the start moment never moves.

create table if not exists porch_private.view_mini_start (
  one        boolean primary key default true check (one),
  starts_at  timestamptz not null
);
alter table porch_private.view_mini_start enable row level security;
revoke all on table porch_private.view_mini_start from public, anon, authenticated;
insert into porch_private.view_mini_start (starts_at)
values (greatest(timestamptz '2026-12-30 00:00+06', now() + interval '6 days')) on conflict do nothing;

-- Opening an app in the view is logged (once per view). Gives the moment from which its rows are shown.
create or replace function public.owner_view_as_open_app(p_session uuid, p_app text)
returns timestamptz language plpgsql security definer set search_path = public, pg_temp as $$
declare v public.owner_view_as_sessions;
begin
  if p_app is null or p_app not in ('notes', 'tasks', 'calendar', 'wallet') then raise exception 'not_allowed'; end if;
  v := porch_private.owner_view_as_check(p_session);
  if v.id is null then return null; end if;
  if not exists (select 1 from public.audit_log where action = 'account.view_as_app'
                  and details->>'session' = v.id::text and details->>'app' = p_app) then
    perform public.audit('account.view_as_app', v.target_profile,
      jsonb_build_object('session', v.id, 'app', p_app, 'reason', v.reason));
  end if;
  return (select starts_at from porch_private.view_mini_start);
end;
$$;
revoke all on function public.owner_view_as_open_app(uuid, text) from public, anon;
grant execute on function public.owner_view_as_open_app(uuid, text) to authenticated;

-- From when this request's view may read an app: nothing (null) until opening it was logged, or outside a view.
create or replace function public.view_as_mini_from(p_app text)
returns timestamptz language sql stable security definer set search_path = public, pg_temp as $$
  select s.starts_at from porch_private.view_mini_start s
   where nullif(current_setting('porch.view_as', true), '') is not null
     and exists (select 1 from public.audit_log where action = 'account.view_as_app'
                  and details->>'session' = current_setting('porch.view_as', true) and details->>'app' = p_app)
$$;
revoke all on function public.view_as_mini_from(text) from public, anon;
grant execute on function public.view_as_mini_from(text) to authenticated;

-- These only narrow "own rows only"; for everybody's own requests nothing changes.
-- mini_streaks and mini_streak_logs keep "never in the owner's view" from 102.
do $$ declare r record; begin
  for r in select * from (values ('mini_notes', 'notes'), ('mini_tasks', 'tasks'), ('mini_events', 'calendar'),
      ('wallet_accounts', 'wallet'), ('wallet_entries', 'wallet'), ('wallet_categories', 'wallet')) x(t, app) loop
    execute format('drop policy if exists "never in the owner''s view" on public.%I', r.t);
    execute format('drop policy if exists "a view reads only apps it logged" on public.%I', r.t);
    execute format('create policy "a view reads only apps it logged" on public.%I as restrictive for select to authenticated
      using ((select coalesce(current_setting(''porch.view_as'', true), '''') = '''')
             or (not deleted and created_at >= (select public.view_as_mini_from(%L))))', r.t, r.app);
  end loop;
end $$;
