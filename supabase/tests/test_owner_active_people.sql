-- "Active now" and the most active people: totals for staff, names for the owner only.
\set ON_ERROR_STOP 1
\set QUIET 1
\pset tuples_only on
\pset format unaligned
set client_min_messages = warning;
begin;
select owner_id as a_owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as a_adam from public.staff_roles where role = 'admin' limit 1 \gset
select po.owner_id as a_alice from public.profile_owners po join public.profiles p on p.id = po.profile_id where p.username = 'alice' \gset
select profile_id as p_owner from public.profile_owners where owner_id = :'a_owner' and is_main \gset
select profile_id as p_alice from public.profile_owners where owner_id = :'a_alice' and is_main \gset
delete from public.presence;
delete from public.app_time;
update public.profiles set status = 'auto', status_visibility = 'friends' where id in (:'p_owner', :'p_alice');
insert into public.presence (user_id, state) values (:'p_owner', 'online'), (:'p_alice', 'online');

-- the clock: 25 seconds since the last "I'm here" count, an hour away does not
alter table public.presence disable trigger user;
update public.presence set updated_at = now() - interval '25 seconds' where user_id = :'p_alice';
update public.presence set updated_at = now() - interval '1 hour' where user_id = :'p_owner';
alter table public.presence enable trigger user;
update public.presence set state = 'online';
select test.ok((select seconds from public.app_time where profile_id = :'p_alice') = 25, 'time between two signs of life counts');
select test.ok(not exists (select from public.app_time where profile_id = :'p_owner'), 'time away does not count');

alter table public.presence disable trigger user;
update public.presence set updated_at = now() - interval '30 minutes' where user_id = :'p_alice';
select set_config('request.jwt.claim.sub', :'a_owner', true);
set local role authenticated;
select test.ok((select r->>'now' = '1' and r->>'hour' = '2' and r->>'day' = '2' from (select public.admin_active()::jsonb r) x), 'each person counts once, by when they were last here');
select test.ok((select count(*) = 2 and count(*) filter (where here) = 1 from public.owner_active_people()), 'the owner sees who is here and who just was');
select test.ok((select r->'people'->0->>'seconds' = '25' and json_array_length(r->'days') = 14 from (select public.owner_most_active(7) r) x), 'most active people and 14 days');
select test.ok(not exists (select from public.app_time), 'even the owner cannot read the raw times of others');
reset role;
update public.profiles set status_visibility = 'nobody' where id = :'p_alice';
set local role authenticated;
select test.ok((select hidden from public.owner_active_people() where id = :'p_alice'), 'someone who hides their status is named to the owner, and marked');
select test.ok(not (select hidden from public.owner_active_people() where id = :'p_owner'), 'others are not marked');
reset role;
update public.profiles set status_visibility = 'everyone', status = 'invisible' where id = :'p_alice';
set local role authenticated;
select test.ok((select hidden from public.owner_active_people() where id = :'p_alice'), 'so is someone invisible');
-- an admin gets the totals, not the names
select set_config('request.jwt.claim.sub', :'a_adam', true);
select test.ok((select public.admin_active()->>'hour' = '2'), 'an admin sees how many');
select test.expect_error('select * from public.owner_active_people()', 'not_allowed');
select test.expect_error('select public.owner_most_active(7)', 'not_allowed');
select set_config('request.jwt.claim.sub', :'a_alice', true);
select test.expect_error('select public.admin_active()', 'not_allowed');
select test.expect_error('select * from public.owner_active_people()', 'not_allowed');
select test.expect_error('select public.owner_most_active(7)', 'not_allowed');
reset role;
rollback;
