-- Uses test.ok and test.expect_error installed by test_core.sql.
\set ON_ERROR_STOP 1
\echo 'Active profile isolation, message requests and mutual follows'
begin;
insert into auth.users(email,raw_user_meta_data)
values ('persona@test','{"username":"persona","display_name":"Person A"}') returning id as account_a \gset
insert into auth.users(email,raw_user_meta_data)
values ('personb@test','{"username":"personb","display_name":"Person B"}') returning id as account_b \gset

set local role authenticated;
select set_config('request.jwt.claim.sub', :'account_a', true);
select public.me() as a \gset
select public.create_page('pagea','Page A','Business') as page \gset
select public.create_bot('fixturebot','Fixture Bot')->>'profile_id' as bot \gset
insert into public.notification_prefs(profile_id) values (public.me());
update public.profiles set message_privacy='nobody', is_private=true where id=public.me();
insert into public.posts(author_id,body,audience) values(public.me(),'private test','public') returning id as post \gset
select test.ok((select audience='friends' from public.posts where id=:post),'private author cannot publish globally');

select set_config('request.jwt.claim.sub', :'account_b', true);
select public.me() as b \gset
select test.expect_error(format('select public.start_direct_chat(%L)', :'a'), 'not_allowed');
select test.ok(public.send_friend_request(:'a')='requested','private follow needs consent');

select set_config('request.jwt.claim.sub', :'account_a', true);
select public.respond_follow_request(:'a', :'b', true);
select set_config('request.jwt.claim.sub', :'account_b', true);
select test.ok(not public.are_friends(:'a', :'b') and not exists(select from public.posts where id=:post),
               'accepted one-way follow cannot see friends-only content');
select set_config('request.jwt.claim.sub', :'account_a', true);
select test.ok(public.send_friend_request(:'b')='friends','reciprocal accepted personal follows');
select set_config('request.jwt.claim.sub', :'account_b', true);
select test.ok(exists(select from public.posts where id=:post),'friend can see private post');
select test.expect_error(format('select public.start_direct_chat(%L)', :'a'), 'not_allowed');

select set_config('request.jwt.claim.sub', :'account_a', true);
update public.profiles set message_privacy='everyone' where id=public.me();
select public.create_group('Personal group',array[:'b'::uuid]) as personal_room \gset
insert into public.messages(chat_id,sender_id,body) values(:'personal_room',public.me(),'hello') returning id as original \gset
select public.set_active_profile(:'page');
select public.create_group('Page group',array[:'b'::uuid]) as page_room \gset

-- B sends both messages after A has switched away from the personal profile.
select set_config('request.jwt.claim.sub', :'account_b', true);
insert into storage.objects(bucket_id,name) values('chat-media',public.me()::text||'/'||:'personal_room'||'/a.jpg');
insert into public.messages(chat_id,sender_id,body,image_url)
values(:'personal_room',public.me(),'@persona','chat-media/'||public.me()::text||'/'||:'personal_room'||'/a.jpg')
returning id as personal_message \gset
insert into public.messages(chat_id,sender_id,body) values(:'page_room',public.me(),'@pagea') returning id as page_message \gset
select test.expect_error(format('select public.set_active_profile(%L)', :'page'), 'not your profile');
reset role;
insert into public.notices(profile_id,title,body) values(:'a','Personal notice','For A'),(:'page','Page notice','For page');

set local role authenticated;
select set_config('request.jwt.claim.sub', :'account_a', true);
select test.ok(public.me()=:'page','page remains selected across requests');
select test.ok(exists(select from public.my_chats() where id=:'page_room' and unread=1)
               and not exists(select from public.my_chats() where id=:'personal_room'),'page unread list');
select test.ok(not exists(select from public.messages where chat_id=:'personal_room')
               and not exists(select from public.chat_members where chat_id=:'personal_room'),'personal rows hidden');
select test.ok(public.message_chat(:personal_message) is null and not public.can_send(:'personal_room', :'a'),
               'helpers hide personal chat metadata');
select test.ok(not exists(select from storage.objects where name=:'b'||'/'||:'personal_room'||'/a.jpg'),
               'page cannot read personal media');
select test.ok(not exists(select from public.mentions where message_id=:personal_message)
               and exists(select from public.mentions where message_id=:page_message),'only page mentions');
select test.ok(not exists(select from public.notifications where user_id=:'a')
               and exists(select from public.notifications where chat_id=:'page_room'),'only page notifications');
select test.ok(not exists(select id from public.notices where profile_id=:'a')
               and exists(select id from public.notices where profile_id=:'page'),'only page notices');
select test.ok(not exists(select from public.notification_prefs where profile_id=:'a'),'personal preferences hidden');
-- Simulate delayed writes from the previous screen.
update public.notification_prefs set messages=false where profile_id=:'a';
update public.notifications set read=true where user_id=:'a';
delete from public.notifications where user_id=:'a';
update public.messages set body='late edit' where id=:original;
update public.chat_members set last_read_id=:personal_message where chat_id=:'personal_room' and profile_id=:'a';
select public.mark_delivered();
select test.expect_error(format('insert into public.messages(chat_id,sender_id,body) values (%L,%L,%L)',
                         :'personal_room', :'a','late reply'),'row-level security');
select test.expect_error(format('insert into public.message_reactions(message_id,profile_id,emoji) values (%s,%L,%L)',
                         :personal_message, :'a','love'),'row-level security');

select public.set_active_profile(:'a');
select test.ok(exists(select from public.my_chats() where id=:'personal_room' and unread=1)
               and not exists(select from public.my_chats() where id=:'page_room'),'switch back restores only personal unread');
select test.ok(exists(select from public.messages where id=:original and body='hello'),'late edit ignored');
select test.ok(exists(select from public.chat_members where chat_id=:'personal_room' and profile_id=:'a'
                      and last_delivered_id<:personal_message),'page delivery leaves personal marker alone');
select test.ok(exists(select from public.notifications where chat_id=:'personal_room' and not read)
               and not exists(select from public.notifications where user_id=:'page'),'personal notification retained');
select test.ok(exists(select from public.notification_prefs where profile_id=:'a' and messages),'personal preferences retained');
select test.ok(public.message_chat(:personal_message)=:'personal_room' and public.message_chat(:page_message) is null,
               'only the personal chat identifier returns');
select test.ok(exists(select from storage.objects where name=:'b'||'/'||:'personal_room'||'/a.jpg'),'media returns');
insert into public.message_reactions(message_id,profile_id,emoji) values(:personal_message,public.me(),'love');

-- A block removes mutual access. Synthetic accepted rows exercise the derived
-- friendship index even when a client normally cannot follow as a bot.
insert into public.blocks(blocker,blocked) values(public.me(),:'b');
select test.ok(not public.are_friends(:'a',:'b') and not public.can_reach(:'a',:'b'),'block ends friendship');
reset role;
insert into public.follows(follower,followee) values(:'page',:'b'),(:'b',:'page'),(:'bot',:'b'),(:'b',:'bot');
select test.ok(not public.are_friends(:'page',:'b') and not public.are_friends(:'bot',:'b'),
               'pages and bots cannot become personal friends');
rollback;
\echo 'profile isolation tests passed'
