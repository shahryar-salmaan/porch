-- 203: a bot of the owner as staff: only reported things everybody can see, a few answers a day, all in the log.
begin;
select id as o from auth.users where email = 'owner@test' \gset
select id as b from auth.users where email = 'bob@test' \gset
select id as a from auth.users where email = 'alice@test' \gset
select id as pb from public.profiles where username = 'bob' \gset
select id as pa from public.profiles where username = 'alice' \gset
select profile_id as po from public.profile_owners where owner_id = :'o' order by is_main desc limit 1 \gset
select p.id as pc from public.profiles p where username = 'carol' \gset
create function pg_temp.room() returns void language sql security definer as $$ delete from porch_private.bot_counts $$;
create function pg_temp.rule_is(k text, n int) returns void language sql security definer as $$ insert into porch_private.rules(key, value) values (k, n) on conflict (key) do update set value = excluded.value $$;
update public.reports set resolved = true;
delete from public.restrictions;
update public.profiles set is_private = false, verified = null where id in (:'pa', :'pb', :'pc');
alter table public.posts disable trigger rate_limit; alter table public.reports disable trigger rate_limit;
insert into public.posts (author_id, body) values (:'pa', 'Win money, click here') returning id as spam \gset
insert into public.posts (author_id, body) values (:'pa', 'A nice day') returning id as nice \gset
insert into public.posts (author_id, body, audience) values (:'pa', 'For friends', 'friends') returning id as quiet \gset
insert into public.posts (author_id, body) values (:'pc', 'From staff') returning id as boss \gset
insert into public.comments (post_id, author_id, body) values (:nice, :'pa', 'Rude words') returning id as rude \gset
insert into public.comments (post_id, author_id, body) values (:quiet, :'pa', 'Among friends') returning id as hush \gset
insert into public.reports (reporter, post_id, category, reason) values (:'pb', :spam, 'spam', 'scam link') returning id as r1 \gset
insert into public.reports (reporter, post_id, category) values (:'pc', :spam, 'spam') returning id as r1b \gset
insert into public.reports (reporter, post_id) values (:'pb', :nice) returning id as r2 \gset
insert into public.reports (reporter, post_id) values (:'pb', :quiet) returning id as r3 \gset
insert into public.reports (reporter, post_id) values (:'pb', :boss) returning id as r4 \gset
insert into public.reports (reporter, comment_id) values (:'pb', :rude) returning id as r5 \gset
insert into public.reports (reporter, comment_id) values (:'pb', :hush) returning id as r6 \gset
insert into public.reports (reporter, profile_id) values (:'pb', :'pa') returning id as r7 \gset
select pg_temp.rule_is('bots.per_person', 5);
select set_config('request.jwt.claim.sub', :'o', true) is not null;
set local role authenticated;
select public.create_bot('helperbot', 'Helper') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select set_config('request.jwt.claim.sub', :'b', true) is not null;
select public.create_bot('bobsbot', 'Bobs') as made2 \gset
select (:'made2'::jsonb)->>'profile_id' as bot2, (:'made2'::jsonb)->>'key' as k2 \gset

\echo 'who may take a bot into the staff'
select test.expect_error(format('select public.set_bot_staff(%L, true)', :'bot2'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'o', true) is not null;
select test.expect_error(format('select public.set_bot_staff(%L, true)', :'bot2'), 'not_allowed');
select test.expect_error(format('select public.bot_staff_reports(%L)', :'k'), 'not staff');
select public.set_bot_staff(:'bot', true), public.set_bot_staff(:'bot', true);
select test.ok((select count(*) from public.audit_log where action = 'bot.staff_on') = 1, 'logged once');
select test.ok((select (x->>'staff')::boolean and (x->>'may_be_staff')::boolean from jsonb_array_elements(public.staff_bots()->'bots') x where x->>'id' = :'bot')
  and (select not (x->>'staff')::boolean and not (x->>'may_be_staff')::boolean from jsonb_array_elements(public.staff_bots()->'bots') x where x->>'id' = :'bot2'), 'the owner sees it, and only their own can be');

\echo 'what it sees'
select set_config('request.jwt.claim.sub', '', true) is not null;
set local role anon;
select public.bot_staff_reports(:'k') as seen \gset
select test.ok((select array_agg((x->>'id')::bigint order by (x->>'id')::bigint) from jsonb_array_elements(:'seen'::jsonb->'reports') x) = array[:r1, :r2, :r5]::bigint[], 'only what everybody can see, each once');
select test.ok((:'seen'::jsonb->>'others')::int = 4, 'the rest is only a number');
select test.ok(:'seen' not like '%bob%' and :'seen' not like '%friends%' and :'seen' not like '%From staff%', 'never who reported, nor private words');
select test.ok((select (x->>'times')::int = 2 and x->>'text' = 'Win money, click here' from jsonb_array_elements(:'seen'::jsonb->'reports') x where (x->>'id')::bigint = :r1), 'reported twice');
select test.expect_error(format('select public.bot_staff_reports(%L)', :'k2'), 'not staff');

\echo 'what it can do'
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r3, 'remove', 'x'), 'only people');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r4, 'remove', 'x'), 'only people');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r6, 'remove', 'x'), 'only people');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r7, 'dismiss', 'x'), 'only people');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L)', :'k', :r1, 'remove'), 'say why');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r1, 'ban', 'x'), 'dismiss, remove or limit');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k2', :r1, 'remove', 'x'), 'not staff');
select test.ok(public.bot_staff_answer(:'k', :r1, 'limit', 'Spam') = 'removed and limited', 'removed, and a day without posts');
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r1b, 'remove', 'x'), 'answered already');
select test.ok(public.bot_staff_answer(:'k', :r5, 'limit', 'Rude') = 'removed', 'a limit that is there stays');
select test.ok(public.bot_staff_answer(:'k', :r2, 'dismiss') = 'dismissed', 'left alone');
reset role;
select test.ok(not exists (select 1 from public.posts where id = :spam) and exists (select 1 from public.posts where id = :nice) and not exists (select 1 from public.comments where id = :rude), 'gone and not gone');
select test.ok((select no_posts and no_comments and not no_messages and until < now() + interval '25 hours' and told = 'Spam' from public.restrictions where profile_id = :'pa'), 'one day, and told why');
select test.ok((select count(*) from public.audit_log where actor_profile = :'bot' and actor_id is null) = 4, 'all under its own name');
-- a few a day
select pg_temp.rule_is('bots.staff_per_day', 3);
insert into public.reports (reporter, post_id) values (:'pc', :nice) returning id as r8 \gset
select test.expect_error(format('select public.bot_staff_answer(%L, %s, %L, %L)', :'k', :r8, 'remove', 'x'), 'enough for today');

\echo 'the owner undoes it, and sends it away'
set local role authenticated;
select set_config('request.jwt.claim.sub', :'o', true) is not null;
select public.owner_undo(id) from public.audit_log where actor_profile = :'bot' and (details->>'post_id')::bigint = :spam and action = 'report.remove';
select public.owner_undo(id) from public.audit_log where actor_profile = :'bot' and action = 'user.restrict';
reset role;
select test.ok(exists (select 1 from public.posts where id = :spam) and not exists (select 1 from public.restrictions where profile_id = :'pa'), 'as it was');
set local role authenticated;
-- 207: the team, in numbers
reset role;
insert into public.audit_log (actor_id, actor_profile, action, target_profile, details) values (:'o', :'po', 'report.dismiss', :'pa', '{"note":"secret words"}');
select pg_temp.room(); select public.bot_staff_team(:'k') as team \gset
select test.ok((select (x ->> 'did')::int >= 1 and (x #>> '{actions,report.dismiss}')::int >= 1 and x ->> 'id' = :'po' from jsonb_array_elements(:'team'::jsonb -> 'team') x where x ->> 'role' = 'owner'), 'how much each one did');
select test.ok(:'team' not like '%secret words%' and jsonb_array_length(:'team'::jsonb -> 'team') = (select count(*) from public.staff_roles) and (:'team'::jsonb #>> '{waiting,reports}')::int >= 1, 'everyone once, nothing about whom or why, and what waits');
select test.expect_error(format('select public.bot_staff_team(%L)', :'k2'), 'not staff');
set local role authenticated;
select public.set_bot_staff(:'bot', false);
select test.expect_error(format('select public.bot_staff_reports(%L)', :'k'), 'not staff');
select public.set_bot_staff(:'bot', true);
reset role;
update public.staff_roles set role = 'admin' where owner_id = :'o';
select test.expect_error(format('select public.bot_staff_reports(%L)', :'k'), 'not staff');
select test.expect_error(format('select public.bot_staff_team(%L)', :'k'), 'not staff');
rollback;
