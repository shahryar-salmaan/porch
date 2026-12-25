-- Run on an EMPTY database server made from Supabase's own Postgres, before a Porch backup is put in.
-- Never on the live one: it throws away the empty auth, storage and public schemas that a new server comes with.
do $$ begin
  if to_regclass('public.profiles') is not null then raise exception 'This database has Porch in it already. Nothing was changed.'; end if;
end $$;
set client_min_messages = warning;
create schema if not exists extensions;
create extension if not exists pgcrypto with schema extensions;
create extension if not exists "uuid-ossp" with schema extensions;
create extension if not exists pg_trgm with schema extensions;
create extension if not exists pg_net with schema extensions;
create extension if not exists pg_cron;
drop schema if exists auth cascade;
drop schema if exists storage cascade;
drop schema public cascade;   -- the backup brings its own
-- the two webhooks (phone notifications) use this function, which Supabase adds when webhooks are turned on
create schema if not exists supabase_functions;
do $$ begin
  if to_regprocedure('supabase_functions.http_request()') is null then
    create function supabase_functions.http_request() returns trigger language plpgsql as $f$ begin return new; end $f$;
    raise warning 'webhooks: a stand-in that sends nothing';
  end if;
end $$;
