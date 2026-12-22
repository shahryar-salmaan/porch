-- 084: About items each follow their own audience; others read them only through profile_about.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('ab_a@test', '{"username":"aba","display_name":"A"}'),
 ('ab_b@test', '{"username":"abb","display_name":"B"}'),
 ('ab_c@test', '{"username":"abc","display_name":"C"}');
select id as ua from auth.users where email='ab_a@test' \gset
select id as ub from auth.users where email='ab_b@test' \gset
select id as uc from auth.users where email='ab_c@test' \gset
select id as pa from public.profiles where username='aba' \gset
select id as pb from public.profiles where username='abb' \gset
select id as pc from public.profiles where username='abc' \gset
-- A and B are friends; C is a stranger.
insert into public.friendships (requester, addressee, status) values (:'pa', :'pb', 'accepted');

set local role authenticated;
set local request.jwt.claim.sub = :'ua';
insert into public.profile_details (profile_id, visibility, current_city, work, birthday, pronouns, languages, links, field_visibility)
values (:'pa', 'everyone', 'Dhaka', 'Designer', '1998-03-12', ' she/her ', array['Bangla', ' bangla', 'English', ''],
        array['https://instagram.com/a', 'not a link', 'https://instagram.com/a', 'javascript:alert(1)'],
        '{"work":"friends","birthday":"only_me","bogus":"everyone","links":"nobody"}');
select test.ok((select pronouns = 'she/her' and languages = array['Bangla','English'] and links = array['https://instagram.com/a']
                 and field_visibility = '{"work":"friends","birthday":"only_me"}'::jsonb
                  from public.profile_details where profile_id = :'pa'), 'A: typing is tidied (trims, repeats, bad links, unknown items)');
select test.ok((select birthday = '1998-03-12' and work = 'Designer' and field_visibility ? 'work' from public.profile_about(:'pa')), 'A: sees all of their own, with the year');

set local request.jwt.claim.sub = :'ub';
select test.ok(not exists (select 1 from public.profile_details where profile_id = :'pa'), 'B: cannot read the table directly');
select test.ok((select current_city = 'Dhaka' and work = 'Designer' and birthday is null and field_visibility = '{}'::jsonb and visibility is null
                  from public.profile_about(:'pa')), 'B (friend): city and work, no birthday (only me), no settings');

set local request.jwt.claim.sub = :'uc';
select test.ok((select current_city = 'Dhaka' and work = '' and pronouns = 'she/her' and links = array['https://instagram.com/a']
                  from public.profile_about(:'pa')), 'C (stranger): everyone items only, not work');

-- birthday shown to friends without the year, then with it
set local request.jwt.claim.sub = :'ua';
update public.profile_details set field_visibility = '{"birthday":"friends"}' where profile_id = :'pa';
set local request.jwt.claim.sub = :'ub';
select test.ok((select birthday = '1904-03-12' and birth_year_hidden from public.profile_about(:'pa')), 'B: birthday without the year');
select test.ok(exists (select 1 from public.friend_birthdays(366) where profile_id = :'pa'), 'B: A is in birthday reminders');
set local request.jwt.claim.sub = :'uc';
select test.ok((select birthday is null from public.profile_about(:'pa')), 'C: no birthday (friends only)');
set local request.jwt.claim.sub = :'ua';
update public.profile_details set show_birth_year = true where profile_id = :'pa';
set local request.jwt.claim.sub = :'ub';
select test.ok((select birthday = '1998-03-12' and not birth_year_hidden from public.profile_about(:'pa')), 'B: the year once A shows it');
set local request.jwt.claim.sub = :'ua';
update public.profile_details set field_visibility = '{"birthday":"only_me"}' where profile_id = :'pa';
set local request.jwt.claim.sub = :'ub';
select test.ok(not exists (select 1 from public.friend_birthdays(366) where profile_id = :'pa'), 'B: no reminder when the birthday is only me');

-- blocks hide everything
reset role;
insert into public.blocks (blocker, blocked) values (:'pa', :'pc');
set local role authenticated;
set local request.jwt.claim.sub = :'uc';
select test.ok(not exists (select 1 from public.profile_about(:'pa')), 'C: nothing once blocked');
reset role;
select test.ok(not has_function_privilege('anon', 'public.profile_about(uuid)', 'execute'), 'not for signed-out visitors');
rollback;
