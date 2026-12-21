begin;
insert into auth.users(email, raw_user_meta_data)
values ('follow_setting@test', '{"username":"followsetting"}') returning id as target_login \gset
select id as target_profile from public.profiles where username = 'followsetting' \gset
select id as alice_login from auth.users where email = 'alice@test' \gset
select id as alice_profile from public.profiles where username = 'alice' \gset
select id as dave_login from auth.users where email = 'dave@test' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'target_login', false);
update public.profiles set follow_privacy = 'following' where id = public.me();
insert into public.follows(follower, followee) values (public.me(), :'alice_profile');

select set_config('request.jwt.claim.sub', :'alice_login', false);
select test.ok(not public.are_friends(public.me(), :'target_profile'), 'before following back the profiles are not friends');
insert into public.follows(follower, followee) values (public.me(), :'target_profile');
select test.ok(public.are_friends(public.me(), :'target_profile'), 'someone you follow can follow you back');

select set_config('request.jwt.claim.sub', :'dave_login', false);
select test.expect_error(format('insert into public.follows(follower,followee) values (public.me(),%L)', :'target_profile'),
  'row-level security');

select set_config('request.jwt.claim.sub', :'target_login', false);
update public.profiles set follow_privacy = 'friends' where id = public.me();

select set_config('request.jwt.claim.sub', :'alice_login', false);
delete from public.follows where follower = public.me() and followee = :'target_profile';
select test.expect_error(format('insert into public.follows(follower,followee) values (public.me(),%L)', :'target_profile'),
  'row-level security');

rollback;
