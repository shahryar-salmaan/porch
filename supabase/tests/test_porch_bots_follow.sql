-- 156: bots follow, but never strangers, and hear who follows them.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('bf_m@test', '{"username":"bfmaker","display_name":"M"}'), ('bf_f@test', '{"username":"bffan","display_name":"F"}'), ('bf_s@test', '{"username":"bfstranger","display_name":"S"}');
select id as um from auth.users where email='bf_m@test' \gset
select id as uf from auth.users where email='bf_f@test' \gset
select id as us from auth.users where email='bf_s@test' \gset
select id as pm from public.profiles where username='bfmaker' \gset
select id as pf from public.profiles where username='bffan' \gset
set local role authenticated; set local request.jwt.claim.sub = :'um';
select (public.create_bot('bftest_bot', 'B') ->> 'key') as key \gset
select id as pb from public.profiles where username='bftest_bot' \gset
reset role; set local role anon; set local request.jwt.claim.sub = '';
create temp table k as select :'key'::text as key; 
select test.ok(public.bot_updates(:'key', null, 10) ->> 'next' is not null, 'the bot starts');
select (public.bot_updates(:'key', null, 10) ->> 'next') as n \gset
select test.ok(public.bot_follow(:'key', p_username => '@bfmaker') = 'accepted', 'it follows its maker');
select test.ok(public.bot_follow(:'key', p_username => 'bfmaker') = 'accepted', 'twice is no error');
select test.expect_error(format('select public.bot_follow(%L, p_username => ''bfstranger'')', (select key from k)), 'a bot can follow its maker');
select test.expect_error(format('select public.bot_follow(%L, p_username => ''nobody_here'')', (select key from k)), 'person not found');
reset role; set local role authenticated; set local request.jwt.claim.sub = :'uf';
insert into public.follows (follower, followee) values (:'pf', :'pb');
reset role; set local role anon; set local request.jwt.claim.sub = '';
select test.ok(public.bot_updates(:'key', :'n', 10) -> 'updates' -> 0 ->> 'type' = 'follow' , 'it hears who followed it');
select test.ok(public.bot_follow(:'key', p_person => :'pf') = 'accepted', 'and can follow back');
reset role;
select test.ok(not exists (select 1 from public.friendships where :'pb' in (requester, addressee)), 'that is no friendship');
select test.ok((select count(*) = 1 from public.notifications where user_id = :'pf' and actor_id = :'pb' and kind = 'follow'), 'the person is told once');
select test.ok((public.follow_counts(:'pb') ->> 'following')::int = 2, 'its profile shows two');
update public.profiles set follow_privacy = 'friends' where id = :'pf'; delete from public.follows where follower = :'pb' and followee = :'pf';
set local role anon;
select test.expect_error(format('select public.bot_follow(%L, p_username => ''bffan'')', (select key from k)), 'they chose who');
select test.ok(public.bot_follow(:'key', p_username => 'bfmaker', p_on => false) = 'none', 'it can stop following');
reset role;
select test.ok((public.follow_counts(:'pb') ->> 'following')::int = 0, 'nobody now');
insert into porch_private.rules (key, value) values ('bots.follows_per_day', 0) on conflict (key) do update set value = 0;
set local role anon;
select test.expect_error(format('select public.bot_follow(%L, p_username => ''bfmaker'')', (select key from k)), 'enough for today');
reset role;
rollback;
