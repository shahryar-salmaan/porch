-- 080: two tidy-ups from Supabase's security check. Nothing changes for anyone using Porch.
--  1. Eight small functions now always look in the right place first (a fixed search path), so
--     they can't be pointed at a look-alike table or function.
--  2. Trigger functions (the database's own "when X happens, also do Y" steps) can no longer be
--     called from outside. Postgres refused to run them that way anyway; the triggers still fire.
-- Safe to run more than once.

alter function public.presence_touch() set search_path = public;
alter function public.notes_before_write() set search_path = public;
alter function public.profile_details_touch() set search_path = public;
alter function public.stories_before_insert() set search_path = public;
alter function public.hash_key(text) set search_path = public;
alter function public.new_bot_key() set search_path = public;
alter function public.notification_prefs_touch() set search_path = public;
alter function public.shared_activity_touch() set search_path = public;

do $$
declare f regprocedure;
begin
  for f in select p.oid::regprocedure from pg_proc p
            where p.pronamespace = 'public'::regnamespace and p.prorettype = 'trigger'::regtype loop
    execute format('revoke execute on function %s from public, anon, authenticated', f);
  end loop;
end $$;
