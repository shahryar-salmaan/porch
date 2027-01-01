-- 155: usernames nobody can take, how often names change, and an old username is kept for a while.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('nr_a@test', '{"username":"nra","display_name":"A"}'), ('nr_b@test', '{"username":"nrb","display_name":"B"}'), ('nr_o@test', '{"username":"nro","display_name":"Owner"}');
select id as ua from auth.users where email='nr_a@test' \gset
select id as ub from auth.users where email='nr_b@test' \gset
select id as uo from auth.users where email='nr_o@test' \gset
select id as pa from public.profiles where username='nra' \gset
select id as pb from public.profiles where username='nrb' \gset
delete from public.staff_roles where role = 'owner';
insert into public.staff_roles (owner_id, role) values (:'uo', 'owner');
select test.expect_error($$insert into auth.users (email, raw_user_meta_data) values ('nr_x@test', '{"username":"admin","display_name":"X"}')$$, 'username_reserved');
create function test.status(u text) returns text language sql as $$ select public.username_status(u) $$;

set local role anon;
select test.ok(test.status('Admin') = 'taken' and test.status('ad.min_12') = 'taken' and test.status('my.porch-fan') = 'taken', 'reserved, with dots, numbers and in the middle');
select test.ok(test.status('badminton') = 'ok' and test.status('admin12345') = 'ok' and test.status('teammate') = 'ok', 'words that only look like one are free');
reset role; set local role authenticated;
set local request.jwt.claim.sub = :'ua';
select test.expect_error($$update public.profiles set username = 'username' where id = public.me()$$, 'username_reserved');
select test.expect_error($$select public.create_bot('porch_helper_bot', 'X')$$, 'username_reserved');
select test.ok(public.my_name_rules() ->> 'username_days' = '30' and not public.my_name_rules() ? 'username_from', 'nothing changed yet: free');
update public.profiles set username = 'nra', display_name = 'A', bio = 'hi' where id = :'pa';
select test.ok(not public.my_name_rules() ? 'username_from', 'saving the same names is no change');
update public.profiles set username = 'nra2', display_name = 'A2' where id = :'pa';
select test.expect_error($$update public.profiles set username = 'nra3' where id = public.me()$$, 'username_too_soon');
select test.ok((public.my_name_rules() ->> 'username_from')::timestamptz between now() + interval '29 days' and now() + interval '31 days', 'and says from when');
update public.profiles set display_name = 'A3' where id = :'pa';
select test.expect_error($$update public.profiles set display_name = 'A4' where id = public.me()$$, 'name_too_soon');
update public.profiles set display_name = 'A3', bio = 'the rest can still be saved' where id = :'pa';
select test.expect_error($$select * from porch_private.name_changes$$, 'permission denied');
select test.expect_error($$select * from public.reserved_words()$$, 'not_allowed');
select test.expect_error($$select public.set_reserved_word('x1', true)$$, 'not_allowed');

set local request.jwt.claim.sub = :'ub';
select test.ok(test.status('nra') = 'taken', 'the old one is kept for a while');
select test.expect_error($$update public.profiles set username = 'nra' where id = public.me()$$, 'username_taken');
reset role; update porch_private.name_changes set changed_at = now() - interval '31 days' where profile_id = :'pa'; set local role authenticated;
select test.ok(test.status('nra') = 'ok', 'then anyone can have it');
set local request.jwt.claim.sub = :'ua';
update public.profiles set username = 'nra', display_name = 'A' where id = :'pa';
select test.ok(test.status('nra2') = 'ok', 'their own old one: they can go back');

-- the owner
set local request.jwt.claim.sub = :'uo';
select test.ok(test.status('admin') = 'ok', 'the owner may take one');
select public.set_reserved_word('Nr-B', true);
select test.ok((select used_by = '{nrb}' from public.reserved_words() where word = 'nrb'), 'and sees who has one');
select test.expect_error($$select public.set_reserved_word('ab', true, true)$$, 'bad_word');
select public.owner_edit_profile(:'pb', 'This username is not for people', null, 'nrbob');
select test.ok((select username = 'nrbob' from public.profiles where id = :'pb'), 'and can change it');
update public.profiles set display_name = 'O1' where id = public.me(); update public.profiles set display_name = 'O2' where id = public.me(); update public.profiles set display_name = 'O3' where id = public.me();
select public.set_reserved_word('nrb', false);
select public.admin_set_rule('names.username_days', 0);
select test.ok((select count(*) = 2 from public.audit_log where action in ('username.reserved', 'username.released') and created_at = now()), 'both are in the audit log');
set local request.jwt.claim.sub = :'ub';
update public.profiles set username = 'nrb' where id = :'pb'; update public.profiles set username = 'nrb5' where id = :'pb';
select test.ok((select username = 'nrb5' from public.profiles where id = :'pb'), 'a limit of 0 is no limit');
reset role;
-- 157: how short and how long
insert into porch_private.rules (key, value) values ('names.username_min', 5), ('names.username_max', 8) on conflict (key) do update set value = excluded.value;
select test.ok(test.status('abcd') = 'username_length 5 8' and test.status('abcdefghi') = 'username_length 5 8' and test.status('abcde') = 'ok', 'too short, too long, right');
set local role authenticated;
select test.expect_error($$update public.profiles set username = 'nrb6' where id = public.me()$$, 'username_length 5 8');
update public.profiles set display_name = 'Bob' where id = :'pb';
select test.ok(true, 'a short one from before is no trouble when other things are saved');
set local request.jwt.claim.sub = :'uo';
select public.owner_edit_profile(:'pb', 'They asked for a short one', null, 'nrb');
select test.ok((select username = 'nrb' from public.profiles where id = :'pb'), 'the owner may give a short one');
reset role;
select porch_private.tidy_daily();
rollback;
