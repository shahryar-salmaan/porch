-- 057: birthday reminders.
begin;
select test.ok(public.birthday_in('2000-02-29', 2027) = '2027-02-28' and public.birthday_in('2000-02-29', 2028) = '2028-02-29',
  '29 February falls on the 28th outside leap years');
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
-- each person's profile id
select profile_id as p_bob from public.profile_owners where owner_id = :'bob' limit 1 \gset
select profile_id as p_alice from public.profile_owners where owner_id = :'alice' limit 1 \gset
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted');
insert into public.profile_details (profile_id, visibility, birthday)
values (:'p_alice', 'friends', ((now() at time zone 'Asia/Dhaka')::date - interval '25 years')::date)
on conflict (profile_id) do update set visibility = 'friends', birthday = excluded.birthday;

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(exists (select 1 from public.friend_birthdays() where profile_id = :'p_alice' and days_away = 0), 'a friend''s birthday today shows');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists (select 1 from public.friend_birthdays() where profile_id = :'p_alice'), 'people who are not friends do not see it');
reset role;
update public.profile_details set visibility = 'only_me' where profile_id = :'p_alice';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not exists (select 1 from public.friend_birthdays() where profile_id = :'p_alice'), 'a birthday kept to yourself stays hidden');
reset role;
rollback;
