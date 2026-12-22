-- 080: trigger functions can't be called from outside, and the touched functions have a fixed
-- search path. The triggers themselves still work.
\set ON_ERROR_STOP on
begin;
select test.ok(not exists (
  select 1 from pg_proc p where p.pronamespace = 'public'::regnamespace and p.prorettype = 'trigger'::regtype
     and (has_function_privilege('anon', p.oid, 'execute') or has_function_privilege('authenticated', p.oid, 'execute'))),
  'no trigger function is callable by visitors or signed-in people');
select test.ok(not exists (
  select 1 from pg_proc p where p.pronamespace = 'public'::regnamespace
     and p.proname in ('presence_touch','notes_before_write','profile_details_touch','stories_before_insert','hash_key','new_bot_key','notification_prefs_touch','shared_activity_touch')
     and not coalesce(p.proconfig::text, '') like '%search_path=public%'),
  'the eight functions have a fixed search path');
select test.ok(public.hash_key('abc') = 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad', 'hash_key still works');
select test.ok(public.new_bot_key() like 'porchbot\_%', 'new_bot_key still works');
-- a trigger still fires for a signed-in person: a new story gets its 24-hour end time
insert into auth.users (email, raw_user_meta_data) values ('st_a@test', '{"username":"sta","display_name":"A"}');
select id as ua from auth.users where email='st_a@test' \gset
select id as pa from public.profiles where username='sta' \gset
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
insert into public.stories (profile_id, text_body) values (:'pa', 'hi');
select test.ok((select expires_at > now() + interval '23 hours' from public.stories where profile_id = :'pa'), 'story trigger still fires');
reset role;
rollback;
