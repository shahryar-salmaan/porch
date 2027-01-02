-- 205: a bot looks at somebody's profile: only what everyone sees. Accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
create function pg_temp.may(b uuid, v text) returns void language sql security definer as $$ update public.bots set can_read = v where profile_id = b $$;
create function pg_temp.room(p_day int) returns void language sql security definer as $$ delete from porch_private.bot_counts; update porch_private.bot_days set n = p_day where what = 'profiles' $$;
delete from public.blocks where :'p_alice' in (blocker, blocked) or :'p_bob' in (blocker, blocked);
update public.profiles set display_name = 'Alice Noor', bio = 'Tea', is_private = false where id = :'p_alice';
delete from public.profile_details where profile_id = :'p_alice';
insert into public.profile_details (profile_id, visibility, relationship_status, partner, work, birthday, gender, field_visibility)
  values (:'p_alice', 'everyone', 'in_relationship', :'p_bob', 'Secret job', '1990-01-02', 'female', '{"work": "friends"}');
update public.profile_details set relationship_status = 'in_relationship', partner = :'p_bob' where profile_id = :'p_alice';
select relationship_status as rel, partner as part from public.profile_details where profile_id = :'p_alice' \gset
insert into porch_private.rules(key, value) values ('bots.per_person', 5) on conflict (key) do update set value = 5;
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.create_bot('lookbot', 'Looker') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select pg_temp.may(:'bot', 'no');
select test.expect_error(format('select public.bot_people(%L, %L)', :'k', 'alice'), 'approval');
select test.expect_error(format('select public.bot_people(%L, %L)', 'x', 'alice'), 'invalid bot key');
select pg_temp.may(:'bot', 'yes');
select public.bot_people(:'k', '@Alice') -> 0 as a \gset
select test.ok(:'a'::jsonb ->> 'name' = 'Alice Noor' and :'a'::jsonb #>> '{about,relationship}' = :'rel' and :'a'::jsonb ->> 'bio' = 'Tea', 'what everyone sees');
select test.ok(:'a'::jsonb #>> '{about,partner}' like '%(@bob)', 'with whom');
select test.ok(:'a' not like '%Secret%' and :'a' not like '%1990%' and :'a' not like '%female%' and :'a' not like '%gender%' and :'a' not like '%birth%', 'nothing for friends only, no birthday or gender');
select test.ok(public.bot_people(:'k', 'noor') #>> '{0,username}' = 'alice' and public.bot_people(:'k', 'ali') #>> '{0,username}' = 'alice', 'found by a part of the name');
select test.ok(public.bot_people(:'k', 'a%') = '[]' and public.bot_people(:'k', 'nobodyhere') = '[]', 'nobody');
select test.expect_error(format('select public.bot_people(%L, %L)', :'k', 'a'), 'say a name');
reset role; update public.profile_details set field_visibility = '{"relationship": "only_me"}' where profile_id = :'p_alice'; select pg_temp.room(1); set local role authenticated;
select test.ok(public.bot_people(:'k', 'alice') #> '{0,about,relationship}' is null and public.bot_people(:'k', 'alice') #> '{0,about,partner}' is null, 'hidden again at once');
reset role; update public.profiles set is_private = true where id = :'p_alice'; set local role authenticated;
select test.ok(public.bot_people(:'k', 'alice') -> 0 ?& array['name', 'private'] and not public.bot_people(:'k', 'alice') -> 0 ?| array['about', 'bio', 'followers'], 'a private profile: only the name');
reset role; insert into public.blocks (blocker, blocked) values (:'p_alice', :'p_bob'); set local role authenticated;
select test.ok(not public.bot_people(:'k', 'alice') @> '[{"username": "alice"}]', 'who blocked its maker is not found');
reset role; select pg_temp.room(200); set local role authenticated;
select test.expect_error(format('select public.bot_people(%L, %L)', :'k', 'bob'), 'at most 200');
rollback;
