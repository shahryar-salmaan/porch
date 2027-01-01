-- 152: bots hear when they are called, and can answer, react, comment and help in a group.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks; delete from public.banned_accounts; delete from public.restrictions; delete from public.staff_roles;
create schema if not exists realtime;
create table pg_temp.told (topic text, event text, payload jsonb);
create or replace function realtime.send(payload jsonb, event text, topic text, private boolean default true) returns void language sql security definer as
  $$ insert into pg_temp.told values (topic, event, payload) $$;
create function pg_temp.old(c uuid) returns void language sql security definer as $$ update public.chats set created_at = now() - interval '1 hour' where id = c $$;
create function pg_temp.told() returns bigint language sql security definer as $$ select count(*) from pg_temp.told where event = 'new' $$;
create function pg_temp.events() returns bigint language sql security definer as $$ select count(*) from porch_private.bot_events $$;
create function pg_temp.allow(w text) returns void language sql security definer as $$ update public.bots set can_post = w where profile_id = (select id from public.profiles where username = 'helperbot') $$;
create function pg_temp.keeps(c uuid) returns text language sql security definer as $$ select string_agg(p.username, ',' order by p.username) from public.chat_members m join public.profiles p on p.id = m.profile_id where m.chat_id = c and m.role = 'admin' $$;
create function pg_temp.room() returns void language sql security definer as $$ delete from porch_private.bot_counts where what <> 'updates' $$;
grant usage on schema realtime to anon, authenticated;
set role authenticated;

select set_config('request.jwt.claim.sub', :'bob', false);
select public.create_bot('helperbot', 'Helper') as made \gset
select (:'made'::json)->>'key' as key, (:'made'::json)->>'profile_id' as bot \gset
select public.create_bot('otherbot', 'Other') as made2 \gset
select (:'made2'::json)->>'key' as key2, (:'made2'::json)->>'profile_id' as bot2 \gset

\echo 'a wrong key opens nothing'
select test.expect_error($$select public.bot_updates('porchbot_wrong')$$, 'invalid bot key');
select test.expect_error($$select public.bot_comment('x', 1, 'hi')$$, 'invalid bot key');
select test.expect_error($$select * from porch_private.bot_events$$, 'permission denied');
select test.expect_error(format($$select porch_private.bot_channel(%L)$$, :'bot'), 'permission denied');
reset role;
select test.ok(not has_function_privilege('anon', 'porch_private.bot_event(uuid,text,uuid,uuid,bigint,bigint,bigint,text)', 'execute')
  and not has_function_privilege('authenticated', 'porch_private.tidy_daily()', 'execute')
  and has_function_privilege('anon', 'public.bot_updates(text,text,int)', 'execute'), 'only the bot_ functions can be called');
set role authenticated;

\echo 'chats: words, the quoted message, an answer to the bot'
select public.create_group('Adda', array[:'p_alice', :'bot2']::uuid[]) as grp \gset
select pg_temp.old(:'grp');
insert into public.messages (chat_id, sender_id, body) values (:'grp', :'p_bob', 'before the bot') returning id as m0 \gset
reset role; set session_replication_role = replica; update public.messages set created_at = now() - interval '1 hour' where id = :m0; set session_replication_role = origin; set role authenticated;
select public.bot_updates(:'key')->>'next' as n0 \gset
select public.add_group_member(:'grp', :'bot');
insert into public.messages (chat_id, sender_id, body) values (:'grp', :'p_bob', 'just talking') returning id as m1 \gset
select test.ok(pg_temp.told() >= 2, 'a running bot is told at once');
insert into public.messages (chat_id, sender_id, body, reply_to) values (:'grp', :'p_bob', 'what does this mean @helperbot', :m0) returning id as m2 \gset
insert into public.messages (chat_id, sender_id, body, reply_to) values (:'grp', :'p_bob', 'old words', :m0);
select public.bot_updates(:'key', :'n0') as u \gset
select test.ok((select array_agg(x->>'type' order by x->>'type') = '{added,message,message,message}' from jsonb_array_elements(:'u'::jsonb->'updates') x), 'added, then three messages');
select test.ok((select count(*) = 1 from jsonb_array_elements(:'u'::jsonb->'updates') x where x->>'type' = 'message' and (x->>'for_me')::boolean and x#>>'{message,reply_to,text}' = 'before the bot'
  and x#>>'{from,username}' = 'bob' and x#>>'{chat,name}' = 'Adda'), 'called about an older message, it may read that one');
select test.ok((select count(*) = 1 from jsonb_array_elements(:'u'::jsonb->'updates') x where x#>>'{message,reply_to,text}' is not null), 'otherwise nothing from before it came');
select test.ok(:'u'::text not like '%just talking%just talking%' and :'u'::text like '%just talking%', 'it hears the group');
select public.bot_send(:'key', :'grp', 'It means hello', :m2) as b1 \gset
select test.ok((select body = 'It means hello' and reply_to = :m2 from public.messages where id = :b1), 'it can answer a message');
insert into public.messages (chat_id, sender_id, body, reply_to) values (:'grp', :'p_bob', 'thanks', :b1);
select public.bot_updates(:'key', :'u'::jsonb->>'next') as u2 \gset
select test.ok(jsonb_array_length(:'u2'::jsonb->'updates') = 1 and (:'u2'::jsonb#>>'{updates,0,for_me}')::boolean and (:'u2'::jsonb#>>'{updates,0,message,reply_to,mine}')::boolean, 'an answer to the bot is for the bot');
select test.ok(pg_temp.events() = 0, 'what it has heard is thrown away');
select test.ok(jsonb_array_length(public.bot_updates(:'key', :'u2'::jsonb->>'next')->'updates') = 0, 'nothing twice');
select test.expect_error(format($$select public.bot_updates(%L, 'abc')$$, :'key'), 'p_after must be');

\echo 'two bots don''t hear each other'
select public.bot_send(:'key2', :'grp', 'hi @helperbot');
select test.ok(jsonb_array_length(public.bot_updates(:'key', :'u2'::jsonb->>'next')->'updates') = 0, 'no message from another bot');

\echo 'the same message is sent once; edit, delete, react, dots, poll'
select public.bot_send(:'key', :'grp', 'once', p_once => '11111111-1111-4111-8111-111111111111') = public.bot_send(:'key', :'grp', 'once', p_once => '11111111-1111-4111-8111-111111111111') as same \gset
select test.ok(:'same', 'sent once');
select public.bot_edit_message(:'key', :b1, 'It means hi');
select test.ok((select body = 'It means hi' and edited_at is not null from public.messages where id = :b1), 'edited');
select test.expect_error(format($$select public.bot_edit_message(%L, %s, 'x')$$, :'key', :m2), 'not a message of this bot');
select test.expect_error(format($$select public.bot_delete_message(%L, %s)$$, :'key', :m2), 'not a message of this bot');
select public.bot_react(:'key', :m2, '👍');
select test.ok((select emoji = '👍' from public.message_reactions where message_id = :m2 and profile_id = :'bot'), 'it can react');
select public.bot_react(:'key', :m2);
select test.ok(not exists (select 1 from public.message_reactions where message_id = :m2), 'and take it away');
select test.expect_error(format($$select public.bot_react(%L, %s, '👍')$$, :'key', :m0), 'message not found');
insert into public.message_reactions (message_id, profile_id, emoji) values (:b1, :'p_bob', '🔥');
select test.ok((select x->>'type' = 'reaction' and x->>'emoji' = '🔥' and (x#>>'{message,id}')::bigint = :b1 from (select public.bot_updates(:'key', :'u2'::jsonb->>'next')->'updates'->0) t(x)), 'it hears a reaction');
select public.bot_typing(:'key', :'grp');
reset role;
select test.ok((select payload->>'id' = :'bot' from pg_temp.told where event = 'typing' and topic = 'typing:' || :'grp'), 'the dots');
set role authenticated;
select public.bot_send(:'key', :'grp', 'Tea or coffee?', p_poll => '{"options":["Tea","Coffee"]}') as poll \gset
select test.ok((select poll->'options' = '["Tea","Coffee"]' from public.messages where id = :poll), 'a poll');
select public.bot_delete_message(:'key', :b1);
select test.ok((select deleted_at is not null and body = '' from public.messages where id = :b1), 'taken back');

\echo 'group: only as an admin, never against admins'
select test.ok((select x->>'bot_is_admin' = 'false' and jsonb_array_length(x->'members') = 4 from (select public.bot_chat(:'key', :'grp')) t(x)), 'who is here');
select test.expect_error(format($$select public.bot_group(%L, %L, 'remove', %L)$$, :'key', :'grp', :'p_alice'), 'not an admin');
select test.expect_error(format($$select public.bot_group(%L, %L, 'rename', p_text => 'x')$$, :'key', :'grp'), 'not an admin');
select public.bot_group(:'key', :'grp', 'nickname', :'p_alice', 'Ali');
select public.set_group_admin(:'grp', :'bot', true);
select public.bot_group(:'key', :'grp', 'rename', p_text => 'New adda');
select public.bot_group(:'key', :'grp', 'pin', p_message => :m2);
select test.ok((select name = 'New adda' from public.chats where id = :'grp') and exists (select 1 from public.message_pins where message_id = :m2)
  and exists (select 1 from public.chat_members where chat_id = :'grp' and nickname = 'Ali'), 'renamed, pinned, nickname');
select test.expect_error(format($$select public.bot_group(%L, %L, 'remove', %L)$$, :'key', :'grp', :'p_bob'), 'or an admin');
select public.bot_group(:'key', :'grp', 'remove', :'p_alice');
select test.ok(not exists (select 1 from public.chat_members where chat_id = :'grp' and profile_id = :'p_alice'), 'removed');
select test.expect_error(format($$select public.bot_group(%L, %L, 'explode')$$, :'key', :'grp'), 'unknown');
select public.bot_updates(:'key')->>'next' as n1 \gset
select public.add_group_member(:'grp', :'p_alice');
select test.ok((select x->>'type' = 'join' and x#>>'{from,username}' = 'alice' from (select public.bot_updates(:'key', :'n1')->'updates'->0) t(x)), 'it hears who comes in');
select public.leave_chat(:'grp');
select test.ok(pg_temp.keeps(:'grp') = 'alice,helperbot', 'a person stays an admin when only the bot is left as one');
select test.expect_error(format($$select public.bot_send(%L, gen_random_uuid(), 'hi')$$, :'key'), 'not in this chat');

\echo 'posts and comments: only where it was called'
select pg_temp.room();
insert into public.posts (author_id, body, audience) values (:'p_bob', 'Nothing for bots', 'public') returning id as post0 \gset
select test.expect_error(format($$select public.bot_comment(%L, %s, 'spam')$$, :'key', :post0), 'nobody called');
select test.expect_error(format($$select public.bot_get_post(%L, %s)$$, :'key', :post0), 'nobody called');
select test.expect_error(format($$select public.bot_like(%L, %s)$$, :'key', :post0), 'nobody called');
select public.bot_updates(:'key')->>'next' as n2 \gset
insert into public.comments (post_id, author_id, body) values (:post0, :'p_bob', '@helperbot is this true?') returning id as c1 \gset
select public.bot_updates(:'key', :'n2') as u3 \gset
select test.ok(jsonb_array_length(:'u3'::jsonb->'updates') = 1 and (select x->>'type' = 'mention' and x#>>'{post,text}' = 'Nothing for bots' and x#>>'{comment,text}' = '@helperbot is this true?'
  from (select :'u3'::jsonb->'updates'->0) t(x)), 'called in a comment: it gets the comment and the post');
select public.bot_comment(:'key', :post0, 'Yes', :c1) as c2 \gset
select test.ok((select reply_to = :c1 and author_id = :'bot' from public.comments where id = :c2), 'it answers there');
select public.bot_like(:'key', :post0, '👍');
select test.ok(jsonb_array_length(public.bot_get_post(:'key', :post0)->'comments') = 2, 'and may read that conversation');
insert into public.posts (author_id, body, audience) values (:'p_bob', 'Secret @helperbot', 'only_me') returning id as post1 \gset
insert into public.posts (author_id, body, audience) values (:'p_bob', 'Hello @helperbot', 'public') returning id as post2 \gset
select public.bot_updates(:'key', :'u3'::jsonb->>'next') as u4 \gset
select test.ok(jsonb_array_length(:'u4'::jsonb->'updates') = 1 and (:'u4'::jsonb#>>'{updates,0,post,id}')::bigint = :post2, 'a post it can''t see tells it nothing');
select test.expect_error(format($$select public.bot_comment(%L, %s, 'x')$$, :'key', :post1), 'nobody called');
select test.expect_error(format($$select public.bot_post(%L, 'Hello')$$, :'key'), 'needs approval');
select pg_temp.allow('yes');
select public.bot_post(:'key', 'Hello Porch') as own \gset
insert into public.comments (post_id, author_id, body) values (:own, :'p_bob', 'Nice') returning id as c3 \gset
select public.bot_comment(:'key', :own, 'Thank you', :c3) as c4 \gset
select test.ok((select x->>'type' = 'comment' from (select public.bot_updates(:'key', :'u4'::jsonb->>'next')->'updates'->0) t(x)), 'something under its own post');
select public.bot_updates(:'key')->>'next' as n3 \gset
insert into public.comments (post_id, author_id, body) values (:post0, :'p_bob', 'root by a person');
select public.bot_comment(:'key', :post2, 'Hi bob') as c5 \gset
insert into public.comments (post_id, author_id, body, reply_to) values (:post2, :'p_bob', 'how are you', :c5);
select public.bot_updates(:'key', :'n3') as u5 \gset
select test.ok(jsonb_array_length(:'u5'::jsonb->'updates') = 1 and (:'u5'::jsonb#>>'{updates,0,type}') = 'reply' and (:'u5'::jsonb#>>'{updates,0,reply_to,text}') = 'Hi bob', 'an answer to its comment');
select public.bot_delete(:'key', p_comment => :c5);
select test.expect_error(format($$select public.bot_delete(%L, %s)$$, :'key', :post0), 'not from this bot');

\echo 'photos'
select public.bot_file_add(:'key', :'grp', 5000, 'image/png') as f \gset
select test.ok(:'f' like :'bot' || '/' || :'grp' || '/%.png', 'a name in its own folder');
select test.ok(public.bot_file_add(:'key', :'grp', 5000, 'text/html') like 'no:%' and public.bot_file_add(:'key', :'grp', 9000000, 'image/png') like 'no:%'
  and public.bot_file_add(:'key', gen_random_uuid(), 5000, 'image/png') like 'no:%', 'not anything, not too big, not elsewhere');
select public.bot_send(:'key', :'grp', '', p_photo => 'chat-media/' || :'f') as pm \gset
select test.ok(public.bot_file_open(:'key', :'f') and not public.bot_file_open(:'key2', gen_random_uuid() || '/' || :'grp' || '/x.jpg'), 'photos of its own chats only');
select test.expect_error(format($$select public.bot_send(%L, %L, '', p_photo => 'chat-media/%s/%s/x.jpg')$$, :'key', :'grp', :'p_bob', :'grp'), 'photo not found');
select public.bot_file_add(:'key', null, 5000, 'image/jpeg') as f2 \gset
select test.ok(public.bot_post(:'key', '', 'https://abc.supabase.co/storage/v1/object/public/photos/' || :'f2') > 0, 'a post with a photo');

\echo 'voice messages'
select public.bot_file_add(:'key', :'grp', 9000, 'audio/mpeg') as v \gset
select test.ok(:'v' like :'bot' || '/' || :'grp' || '/%.mp3' and public.bot_file_add(:'key', :'grp', 1100000, 'audio/mp4') like 'no: a voice%'
  and public.bot_file_add(:'key', :'grp', 9000, 'audio/ogg') like 'no: only m4a%' and public.bot_file_add(:'key', null, 9000, 'audio/wav') like 'no: voice%', 'one of three kinds, 1 MB, chats only');
select public.bot_voice(:'key', :'grp', 'chat-media/' || :'v', 4200, '0123456789abcdef', p_once => '11111111-2222-4333-8444-555555555555') as vm \gset
reset role;
select test.ok((select audio_ms = 4200 and audio_wave = '0123456789abcdef' and body = '' and sender_id = :'bot' from public.messages where id = :vm)
  and public.bot_voice(:'key', :'grp', 'chat-media/' || :'v', 4200, p_once => '11111111-2222-4333-8444-555555555555') = :vm, 'sent, and only once');
set role authenticated;
select test.expect_error(format($$select public.bot_voice(%L, %L, 'chat-media/%s', 61001)$$, :'key', :'grp', :'v'), 'a minute at most');
select test.expect_error(format($$select public.bot_voice(%L, %L, 'chat-media/%s', 900)$$, :'key', :'grp', :'f'), 'voice message not found');
select test.expect_error(format($$select public.bot_voice(%L, %L, 'chat-media/%s/%s/x.mp3', 900)$$, :'key', :'grp', :'p_bob', :'grp'), 'voice message not found');
select test.expect_error(format($$select public.bot_send(%L, %L, '', p_photo => 'chat-media/%s')$$, :'key', :'grp', :'v'), 'photo not found');
select test.ok(not public.bot_file_open(:'key', :'v'), 'a bot can''t open voice messages');

\echo 'blocked, and too fast'
insert into public.blocks (blocker, blocked) values (:'p_bob', :'bot');
select test.ok(jsonb_array_length((public.bot_updates(:'key', :'u5'::jsonb->>'next'))->'updates') = 0, 'nothing');
insert into public.comments (post_id, author_id, body) values (:post0, :'p_bob', '@helperbot hello?');
select test.ok(jsonb_array_length((public.bot_updates(:'key', :'u5'::jsonb->>'next'))->'updates') = 0, 'a bot somebody blocked hears nothing from them');
select test.expect_error(format($$select public.bot_comment(%L, %s, 'x')$$, :'key', :post0), 'nobody called');
select test.expect_error(format($$select count(public.bot_typing(%L, %L)) from generate_series(1, 40)$$, :'key', :'grp'), 'slow down');
reset role;
\echo 'staff watch over bots'
insert into public.staff_roles (owner_id, role) values (:'alice', 'owner'), ((select id from auth.users where email = 'carol@test'), 'bots');
create function pg_temp.set_rule(k text, v int) returns void language sql security definer as $$ insert into porch_private.rules (key, value) values (k, v) on conflict (key) do update set value = excluded.value $$;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error('select public.staff_bots()', 'not_allowed');
select test.expect_error(format('select public.staff_pause_bot(%L, 1, %L)', :'bot', 'x'), 'not_allowed');
select test.ok(public.bots_waiting() = 0, 'others see nothing');
reset role; select id as carol from auth.users where email = 'carol@test' \gset
set role authenticated; select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select x->>'maker' is null and (x#>>'{today,messages}')::int > 0 and (x->>'running')::boolean from jsonb_array_elements(public.staff_bots()->'bots') x where x->>'username' = 'helperbot'), 'numbers, not who made it');
select test.expect_error(format('select public.staff_pause_bot(%L, 1, %L)', :'bot', ' '), 'reason_required');
select public.staff_pause_bot(:'bot', 2, 'too many messages');
select test.expect_error(format('select public.bot_get_me(%L)', :'key'), 'paused: too many messages');
select test.expect_error(format('select public.bot_get_updates(%L)', :'key'), 'paused');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select pause_reason = 'too many messages' from public.bots where profile_id = :'bot'), 'its maker sees why');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select x->>'maker' = 'bob' and (x->>'paused')::boolean from jsonb_array_elements(public.staff_bots()->'bots') x where x->>'username' = 'helperbot'), 'the owner sees who made it');
select public.owner_undo((select max(id) from public.audit_log where action = 'bot.paused'));
select test.ok(public.bot_get_me(:'key')->>'username' = 'helperbot', 'undone: it goes on');
select public.owner_undo((select max(id) from public.audit_log where action = 'bot.resumed'));
select test.expect_error(format('select public.bot_get_me(%L)', :'key'), 'paused');
select public.staff_resume_bot(:'bot');
\echo 'too fast again and again: it is paused by itself'
select pg_temp.room(); select pg_temp.set_rule('bots.messages_per_minute', 2); select pg_temp.set_rule('bots.strikes', 1);
select public.bot_send_message(:'key', :'grp', 'one');
select public.bot_send_message(:'key', :'grp', 'two');
select test.expect_error(format('select public.bot_send_message(%L, %L, %L)', :'key', :'grp', 'three'), 'paused: it kept going');
select test.ok(public.bots_waiting() >= 1 and (select (x->>'paused_by_itself')::boolean and (x->>'look')::boolean from jsonb_array_elements(public.staff_bots()->'bots') x where x->>'username' = 'helperbot'), 'staff are told');
select public.staff_resume_bot(:'bot'); select pg_temp.set_rule('bots.strikes', 0); select pg_temp.room();
select pg_temp.set_rule('bots.messages_per_day', 1);
select test.expect_error(format('select public.bot_send(%L, %L, %L)', :'key', :'grp', 'x'), 'enough for today');
select pg_temp.set_rule('bots.messages_per_day', 1000); select pg_temp.set_rule('bots.all_per_minute', 0);
select test.expect_error(format('select public.bot_send(%L, %L, %L)', :'key', :'grp', 'x'), 'all bots together');
select pg_temp.set_rule('bots.on', 0);
select test.expect_error(format('select public.bot_updates(%L)', :'key'), 'switched off');
select pg_temp.set_rule('bots.on', 1); select pg_temp.set_rule('bots.per_person', 2);
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error($$select public.create_bot('thirdbot', 'x')$$, 'limit');
select pg_temp.set_rule('bots.per_person', 3);
reset role;
\echo 'gone with its owner'
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select public.create_bot('lastbot', 'Last') as made3 \gset
select public.bot_updates((:'made3'::json)->>'key');
select public.delete_bot(((:'made3'::json)->>'profile_id')::uuid);
select test.expect_error(format($$select public.bot_updates(%L)$$, (:'made3'::json)->>'key'), 'invalid bot key');
rollback;
