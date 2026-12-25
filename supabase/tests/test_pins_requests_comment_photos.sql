-- 128: several pinned messages, taking back a declined request, photos in comments.
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('pr_a@test', '{"username":"pra","display_name":"A"}'),
 ('pr_b@test', '{"username":"prb","display_name":"B"}'),
 ('pr_c@test', '{"username":"prc","display_name":"C"}');
select id as ua from auth.users where email='pr_a@test' \gset
select id as ub from auth.users where email='pr_b@test' \gset
select id as uc from auth.users where email='pr_c@test' \gset
select id as pa from public.profiles where username='pra' \gset
select id as pb from public.profiles where username='prb' \gset
select id as pc from public.profiles where username='prc' \gset
set local role authenticated;

-- a request, declined by accident
set local request.jwt.claim.sub = :'ua';
select public.start_direct_chat(:'pb') as dm \gset
insert into public.messages(chat_id,sender_id,body) values (:'dm', :'pa', 'hello b') returning id as m1 \gset
select test.expect_error(format('select public.undo_decline_request(%L)', :'dm'), 'not_allowed');
select test.expect_error(format('select public.set_pin(''message'',%s,true)', :m1), 'not_allowed');
set local request.jwt.claim.sub = :'ub';
select test.expect_error(format('select public.undo_decline_request(%L)', :'dm'), 'not_allowed');
select public.answer_chat_request(:'dm', false);
select test.ok((select count(*) from public.my_chats()) = 0, 'a declined request leaves the list');
select test.ok((select other_username from public.declined_requests()) = 'pra', 'and is among the declined ones');
select test.expect_error(format('select public.answer_chat_request(%L,false)', :'dm'), 'not_allowed');
set local request.jwt.claim.sub = :'ua';
select test.ok((select count(*) from public.declined_requests()) = 0, 'the sender has no such list');
select test.expect_error(format('select public.answer_chat_request(%L,true)', :'dm'), 'not_allowed');
select test.expect_error(format('select public.undo_decline_request(%L)', :'dm'), 'not_allowed');
select test.expect_error(format('insert into public.messages(chat_id,sender_id,body) values (%L,%L,''again'')', :'dm', :'pa'), 'request_pending');
set local request.jwt.claim.sub = :'uc';
select test.expect_error(format('select public.answer_chat_request(%L,true)', :'dm'), 'not_allowed');
select test.expect_error(format('select public.undo_decline_request(%L)', :'dm'), 'not_allowed');
set local request.jwt.claim.sub = :'ub';
select public.undo_decline_request(:'dm');
select test.ok((select request_state from public.my_chats()) = 'pending', 'undo: it waits in the requests again');
select public.answer_chat_request(:'dm', false);
select public.answer_chat_request(:'dm', true);
select test.ok((select request_state from public.my_chats()) = 'open', 'a declined request can be accepted later');
select test.ok((select count(*) from public.declined_requests()) = 0, 'and is no longer among the declined');
insert into public.messages(chat_id,sender_id,body) values (:'dm', :'pb', 'hello a') returning id as m2 \gset

-- several pins, at most 50
select public.set_pin('message', :m1, true);
select public.set_pin('message', :m2, true);
select public.set_pin('message', :m2, true);
select test.ok((select count(*) from public.message_pins where chat_id = :'dm') = 2, 'two pinned messages');
select test.expect_error(format('insert into public.message_pins(chat_id,message_id) values (%L,%s)', :'dm', :m1), 'permission denied');
set local request.jwt.claim.sub = :'uc';
select test.ok((select count(*) from public.message_pins where chat_id = :'dm') = 0, 'outsiders see none');
select test.expect_error(format('select public.set_pin(''message'',%s,false)', :m1), 'not_allowed');
reset role;
insert into public.messages(chat_id,sender_id,body) select :'dm', :'pa', 'n' || i from generate_series(1, 49) i;
insert into public.message_pins(chat_id,message_id) select chat_id, id from public.messages where chat_id = :'dm' and body ~ '^n[0-9]+$' and body <> 'n49';
select id as last from public.messages where chat_id = :'dm' and body = 'n49' \gset
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
select test.expect_error(format('select public.set_pin(''message'',%s,true)', :last), 'too_many_pinned_messages');
reset role;
update public.messages set deleted_at = now() where id = :m2;
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
select public.set_pin('message', :last, true);
select test.ok((select count(*) from public.message_pins where chat_id = :'dm') = 50, 'a deleted one makes room');
select public.set_pin('message', :last, false);
select test.ok((select count(*) from public.message_pins where chat_id = :'dm') = 49, 'unpin takes away only that one');

-- a photo in a comment
insert into public.posts (author_id, body) values (:'pa', 'post') returning id as post \gset
\set base 'https://abc.supabase.co/storage/v1/object/public/photos/'
insert into public.comments(post_id,author_id,body,image_url) values (:post, :'pa', '', :'base' || :'pa' || '/1-2.jpg') returning id as c \gset
insert into public.comments(post_id,author_id,body,image_url) values (:post, :'pa', 'look', :'base' || :'pa' || '/1-3.gif');
select test.expect_error(format('insert into public.comments(post_id,author_id,body) values (%s,%L,'' '')', :post, :'pa'), 'check constraint');
select test.expect_error(format('insert into public.comments(post_id,author_id,body,image_url) values (%s,%L,''x'',%L)', :post, :'pa', :'base' || :'pb' || '/1-2.jpg'), 'check constraint');
select test.expect_error(format('insert into public.comments(post_id,author_id,body,image_url) values (%s,%L,''x'',''https://evil.example/x.jpg'')', :post, :'pa'), 'check constraint');
select test.expect_error(format('insert into public.comments(post_id,author_id,body,image_url) values (%s,%L,''x'',%L)', :post, :'pa', :'base' || :'pa' || '/1.jpg?x=https://evil.example'), 'check constraint');
select test.expect_error(format('update public.comments set image_url = null where id = %s', :c), 'permission denied');
update public.comments set body = 'words later' where id = :c;
update public.comments set body = '' where id = :c;
select test.ok((select image_url is not null and body = '' and edited_at is not null from public.comments where id = :c), 'words can change, the photo stays');
set local request.jwt.claim.sub = :'uc';
insert into public.reports(reporter, comment_id, reason) values (:'pc', :c, 'bad photo');
reset role;
select test.ok((select reported_image like '%/1-2.jpg' from public.reports where comment_id = :c), 'a report keeps the photo');
select test.ok(not has_function_privilege('anon', 'public.declined_requests()', 'execute')
  and not has_function_privilege('anon', 'public.undo_decline_request(uuid)', 'execute')
  and not has_function_privilege('anon', 'public.answer_chat_request(uuid,boolean)', 'execute'), 'signed-out visitors have no access');
rollback;
