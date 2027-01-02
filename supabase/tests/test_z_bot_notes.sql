-- 210: a bot's note, and who finds it in the row at the top of Chats. Accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as other from auth.users where email = 'alice@test' \gset
create function pg_temp.allow(b uuid) returns void language sql security definer as $$ update public.bots set can_post = 'yes' where profile_id = b $$;
create function pg_temp.room() returns void language sql security definer as $$ delete from porch_private.bot_counts $$;
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.create_bot('notebot', 'Notes') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select test.expect_error(format('select public.bot_note(%L, ''hi'')', :'k'), 'needs approval');
select pg_temp.allow(:'bot');
select test.expect_error(format('select public.bot_note(%L, %L)', :'k', repeat('a', 61)), '60 letters');
select public.bot_note(:'k', '  brb,   raining ') is not null;
select public.bot_note(:'k', 'tea first') is not null;
select test.ok((select count(*) = 1 and max(body) = 'tea first' and max(audience) = 'everyone' and bool_and(expires_at > now() + interval '23 hours') from public.notes where profile_id = :'bot'), 'one note, the newest');
select test.ok((select body = 'tea first' and profile ->> 'username' = 'notebot' from public.bot_notes()), 'its maker finds it');
select set_config('request.jwt.claim.sub', :'other', true) is not null;
select test.ok(not exists (select 1 from public.bot_notes()), 'not who doesn''t follow it');
select public.me() as al \gset
reset role; insert into public.follows (follower, followee, status) values (:'al', :'bot', 'accepted') on conflict do nothing; set local role authenticated;
select test.ok((select count(*) = 1 from public.bot_notes()), 'who follows it does');
reset role; insert into public.blocks (blocker, blocked) values (:'al', :'bot'); set local role authenticated;
select test.ok(not exists (select 1 from public.bot_notes()), 'not once blocked');
select public.bot_note(:'k') is not null;
reset role;
select test.ok(not exists (select 1 from public.notes where profile_id = :'bot'), 'taken away');
select test.ok(not has_function_privilege('anon', 'public.bot_notes()', 'execute') and has_function_privilege('anon', 'public.bot_note(text, text)', 'execute'), 'rights');
rollback;
