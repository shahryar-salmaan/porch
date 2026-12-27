-- What a backup doesn't hold, because it belongs to the server and not to Porch's tables. Safe to run again.
-- Keep this the same as the live database (tools/restore-check.sh runs it every night on a copy).

-- a new schema "public" lacks this, and a backup doesn't say so
grant usage on schema public to public;

-- the clock jobs (migrations 046, 105, 124, 139, 140, 144, 158); how many there are is also in check.sql
select cron.schedule('porch-expire-chat-messages', '* * * * *', 'select public.expire_chat_messages()');
select cron.schedule('porch-old-app-time', '20 21 * * *', 'select porch_private.tidy_daily()');
select cron.schedule('porch-feed-popular', '*/5 * * * *', 'select public.refresh_feed_popular()');
select cron.schedule('porch-popular-people', '17 * * * *', 'select public.refresh_popular_people()');
select cron.schedule('porch-old-videos', '27 * * * *', 'select public.expire_videos()');
select cron.schedule('porch-old-calls', '41 * * * *', 'select public.tidy_calls()');
select cron.schedule('porch-old-stories', '13 * * * *', 'select public.expire_stories()');
select cron.schedule('porch-badges', '10 13 * * *', 'select porch_private.give_automatic_badges()');

-- live updates: only these tables (migrations 052, 140)
do $$ declare t text; begin
  if not exists (select from pg_publication where pubname = 'supabase_realtime') then create publication supabase_realtime; end if;
  foreach t in array array['calls', 'chat_members', 'chats', 'friendships', 'message_reactions', 'messages', 'notifications', 'site_announcement'] loop
    if not exists (select from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t) then
      execute format('alter publication supabase_realtime add table public.%I', t);
    end if;
  end loop;
end $$;

-- the limits, and the check before every request ("See as them", migration 102)
alter role anon set statement_timeout = '3s';
alter role authenticated set statement_timeout = '8s';
alter role authenticator set statement_timeout = '8s';
alter role authenticator set lock_timeout = '8s';
alter role authenticator set pgrst.db_pre_request = 'public.porch_before_request';
analyze;
