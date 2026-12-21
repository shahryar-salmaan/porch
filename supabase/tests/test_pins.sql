begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.me() as p_bob \gset
insert into public.posts(author_id,body) values (public.me(),'Pin test') returning id as post \gset
insert into public.posts(author_id,body,audience) values (public.me(),'Private pin','only_me') returning id as secret \gset
select public.set_pin('post',:post,true);
select public.set_pin('post',:secret,true);
select public.set_pin('post',:post,false);
select test.ok(exists(select from public.profile_pins where post_id=:secret),'stale unpin preserves newer pin');
select public.create_group('Pin fixture',array[:'p_alice'::uuid]) as room \gset
insert into public.messages(chat_id,sender_id,body) values (:'room',public.me(),'Keep') returning id as msg \gset
select public.set_pin('message',:msg,true);
select public.set_chat_disappearing(:'room',3600);
insert into public.messages(chat_id,sender_id,body) values (:'room',public.me(),'Temporary') returning id as temp \gset
select test.expect_error(format('select public.set_pin(''message'',%s,true)',:temp),'not_allowed');
insert into public.hidden_badges values (public.me(),'early_supporter');
select test.ok('early_supporter'=any(public.earned_badges(public.me())), 'hiding retains award');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists(select from public.profile_pins where profile_id=:'p_bob'),'no private pin leak');
select test.ok(not exists(select from public.hidden_badges where profile_id=:'p_bob'),'private preferences');
select test.ok(not (select 'early_supporter'=any(badges) from public.profile_badges where id=:'p_bob'),'badge hidden');
select test.expect_error(format('select public.set_pin(''post'',%s,true)',:post),'not_allowed');
select test.ok(exists(select from public.message_pins where message_id=:msg),'member sees pin');
select test.expect_error(format('select public.set_pin(''message'',%s,false)',:msg),'not_allowed');
insert into public.comments(post_id,author_id,body) values (:post,public.me(),'Pin me') returning id as c \gset
select test.expect_error(format('select public.set_pin(''comment'',%s,true)',:c),'not_allowed');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists(select from public.message_pins where chat_id=:'room'),'outsider cannot read pin');
select test.expect_error(format('select public.set_pin(''message'',%s,true)',:msg),'not_allowed');
select set_config('request.jwt.claim.sub', :'bob', false);
select public.set_pin('comment',:c,true);
select test.ok(exists(select from public.comment_pins where comment_id=:c),'author pins comment');
delete from public.hidden_badges where profile_id=public.me();
select test.ok((select 'early_supporter'=any(badges) from public.profile_badges where id=public.me()),'can restore badge');
select public.set_pin('message',:msg,false);
select test.ok(not exists(select from public.message_pins where chat_id=:'room'),'unpin');
select public.start_direct_chat(:'p_alice') as dm \gset
insert into public.messages(chat_id,sender_id,body) values (:'dm',public.me(),'Direct') returning id as direct_msg \gset
select set_config('request.jwt.claim.sub', :'alice', false);
select public.answer_chat_request(:'dm',true) where exists
  (select from public.chat_members where chat_id=:'dm' and profile_id=public.me() and request_state='pending');
select public.set_pin('message',:direct_msg,true);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(exists(select from public.message_pins where message_id=:direct_msg),'other participant pins direct message');
select public.set_pin('message',:direct_msg,false);
select test.ok(not exists(select from public.message_pins where chat_id=:'dm'),'either participant can unpin');
rollback;
