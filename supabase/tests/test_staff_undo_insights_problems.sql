-- 151: undo from the audit log, totals about people, staff work, and "Report a problem".
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.staff_roles; delete from public.banned_accounts; delete from public.restrictions;
insert into public.staff_roles (owner_id, role) values (:'alice', 'owner'), (:'carol', 'safety');
insert into public.coin_balances (profile_id, balance) values (:'p_bob', 5) on conflict (profile_id) do update set balance = 5;
create function pg_temp.last() returns bigint language sql security definer as $$ select max(id) from public.audit_log $$;
create function pg_temp.banned(p uuid) returns boolean language sql security definer as $$ select exists (select 1 from public.banned_accounts where owner_id = p) $$;
create function pg_temp.has(p uuid, n bigint) returns boolean language sql security definer as $$ select balance = n from public.coin_balances where profile_id = p $$;
set role authenticated;

-- facts: your own only, a made-up country is left out
select set_config('request.jwt.claim.sub', :'bob', false);
select public.set_my_gender('male');
select public.set_my_facts('BD', 'Dhaka Division', 'Dhaka', 'android 1.0.228', 'Android 14', 'en');
select public.set_my_facts('XX', '', '', 'web', 'Windows', 'bn');
select test.ok((select gender = 'male' and country = 'BD' and city = 'Dhaka' and app = 'web' from public.person_facts), 'an unknown place keeps the last one');
select test.expect_error($$select public.set_my_gender('robot')$$, 'bad_choice');
select test.expect_error($$update public.person_facts set gender = 'female'$$, 'permission denied');
select test.expect_error($$select public.owner_insights()$$, 'not_allowed');
select test.expect_error($$select public.owner_staff_work()$$, 'not_allowed');
select test.expect_error($$select public.owner_undo(1)$$, 'not_allowed');
insert into public.posts (author_id, body, audience) values (public.me(), 'Hello from bob', 'public') returning id as post \gset
insert into public.comments (post_id, author_id, body) values (:post, public.me(), 'My comment') returning id as comment \gset
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) = 0 from public.person_facts), 'nobody sees another person''s facts');
select test.expect_error($$select public.owner_insights()$$, 'not_allowed');

-- staff do things
select public.mod_remove_comment(:comment, 'rude'); select pg_temp.last() as l_comment \gset
select public.mod_remove_post(:post, 'spam'); select pg_temp.last() as l_post \gset
select public.set_restrictions(:'p_bob', true, false, false, 3, 'x'); select pg_temp.last() as l_limit \gset
select public.suspend_profile_owner(:'p_bob', 'calm down', 5); select pg_temp.last() as l_suspend \gset
select test.expect_error(format($$select public.owner_undo(%s)$$, :l_post), 'not_allowed');

-- the owner turns them back
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$select public.owner_undo(%s)$$, :l_comment), 'undo_gone');   -- its post is gone
select public.owner_undo(:l_post);
select test.ok((select body = 'Hello from bob' and author_id = :'p_bob' from public.posts where id = :post), 'the post is back with its own number');
select public.owner_undo(:l_comment);
select test.ok((select body = 'My comment' from public.comments where id = :comment), 'and then the comment');
select test.expect_error(format($$select public.owner_undo(%s)$$, :l_post), 'undo_done');
select public.owner_undo(:l_suspend);
select test.ok(not pg_temp.banned(:'bob'), 'no longer suspended');
select test.expect_error(format($$select public.owner_undo(%s)$$, pg_temp.last() - 100000), 'undo_no');
select public.owner_undo(pg_temp.last());   -- the lifting itself: suspended again, for as long as it was
select test.ok(pg_temp.banned(:'bob'), 'suspended again');
select public.unban_profile_owner(:'p_bob');
select public.owner_undo(:l_limit);
reset role; select test.ok((select count(*) = 0 from public.restrictions), 'no limits any more'); set role authenticated;
select public.owner_give_coins(:'p_bob', 40, 'gift', gen_random_uuid()); select pg_temp.last() as l_coins \gset
select public.owner_undo(:l_coins);
select test.ok(pg_temp.has(:'p_bob', 5), 'the coins are back');
select public.set_verified(:'p_bob', 'official'); select pg_temp.last() as l_badge \gset
select public.set_verified(:'p_bob', 'creator');
select test.expect_error(format($$select public.owner_undo(%s)$$, :l_badge), 'undo_changed');
select public.owner_undo(pg_temp.last());
select test.ok((select verified = 'official' from public.profiles where id = :'p_bob'), 'the badge from before');
select public.set_staff_powers(:'p_carol', array['reports.view']); select pg_temp.last() as l_powers \gset
select public.owner_undo(:l_powers);
reset role; select test.ok((select extra = '{}' and without = '{}' from public.staff_roles where owner_id = :'carol'), 'the powers from before'); set role authenticated;
select public.set_staff_role(:'p_carol', 'support');
select public.owner_undo(pg_temp.last());
reset role; select test.ok((select role = 'safety' from public.staff_roles where owner_id = :'carol'), 'the role from before'); set role authenticated;

-- numbers
select public.owner_insights() as i \gset
select test.ok((:'i'::jsonb -> 'people')::int > 0 and :'i'::jsonb -> 'cities' @> '[{"name": "Dhaka, BD", "n": 1}]' and :'i'::jsonb -> 'gender' @> '[{"name": "male", "n": 1}]'
  and jsonb_array_length(:'i'::jsonb -> 'weeks') = 8 and jsonb_array_length(:'i'::jsonb -> 'hours') = 24, 'totals');
select test.ok((select (x ->> 'total')::int >= 4 and (x ->> 'undone')::int = 4 from jsonb_array_elements(public.owner_staff_work(30)) x where x ->> 'username' = 'carol'), 'what carol did');

-- problems
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error($$select public.send_problem('problem', 'hi', '')$$, 'bad_problem');
select test.expect_error($$select public.send_problem('problem', 'The app closes', '', array['someone/else.jpg'])$$, 'bad_problem');
select test.ok(public.problem_upload_ok(:'p_bob' || '/' || gen_random_uuid() || '.jpg') and not public.problem_upload_ok(:'p_alice' || '/' || gen_random_uuid() || '.jpg'), 'pictures only in your own folder');
select public.send_problem('problem', 'The app closes when I open Notes', 'Android 14') as pr \gset
select test.ok((select count(*) = 1 from public.my_problems()), 'you see your own');
select test.ok(public.staff_waiting() = '{}'::jsonb, 'nobody else gets a number');
select test.expect_error($$select public.staff_problems()$$, 'not_allowed');
select test.expect_error($$select * from public.problem_reports$$, 'permission denied');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error($$select public.staff_problems()$$, 'not_allowed');   -- safety doesn't have this power
select test.ok((public.staff_waiting() ->> 'problems')::int = 0, 'and no number');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.set_staff_powers(:'p_carol', array['problems.handle']);
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) = 1 from public.staff_problems()), 'given by the owner, she does');
select test.ok((public.staff_waiting() ->> 'problems')::int = 1, 'counted for the little number');
select public.handle_problem(:pr, 'done', 'Fixed in the next version');
select test.ok((select count(*) = 0 from public.staff_problems()) and (select count(*) = 1 from public.staff_problems(true)), 'done');
select test.ok((public.staff_waiting() ->> 'problems')::int = 0, 'nothing waits');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select status = 'done' and answer = 'Fixed in the next version' from public.my_problems()), 'and bob reads the answer');
select test.expect_error(format($$select public.handle_problem(%s, 'new')$$, :pr), 'not_allowed');
select set_config('request.jwt.claim.sub', :'carol', false);
select public.delete_problem(:pr);
reset role;
select test.ok((select count(*) = 0 from public.problem_reports), 'deleted');
rollback;
