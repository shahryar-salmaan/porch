-- 202: bots invite people, start a group for their maker, stories, quotes, corrections, bio. Accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
create function pg_temp.room() returns void language sql security definer as $$ delete from porch_private.bot_counts where what <> 'updates' $$;
create function pg_temp.allow(b uuid) returns void language sql security definer as $$ update public.bots set can_post = 'yes' where profile_id = b $$;
create function pg_temp.rule_is(k text, n int) returns void language sql security definer as $$ insert into porch_private.rules(key, value) values (k, n) on conflict (key) do update set value = excluded.value $$;
create function pg_temp.says(p uuid, c uuid) returns text language sql security definer as $$ select answer from porch_private.group_invites where profile_id = p and chat_id = c $$;
update public.profiles set message_privacy = 'everyone' where id = :'p_alice';
delete from public.blocks where :'p_alice' in (blocker, blocked);
select pg_temp.rule_is('bots.per_person', 5);
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.create_bot('personbot', 'Persona') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset

\echo 'seen'
create function pg_temp.read_to(p uuid, c uuid) returns bigint language sql security definer as $$ select last_read_id from public.chat_members where profile_id = p and chat_id = c $$;
select public.create_group('Seen', array[:'bot']::uuid[]) as sr \gset
insert into public.messages (chat_id, sender_id, body) values (:'sr', :'p_bob', 'one') returning id as m1 \gset
insert into public.messages (chat_id, sender_id, body) values (:'sr', :'p_bob', 'two') returning id as m2 \gset
select public.bot_seen(:'k', :'sr', :m1);
select test.ok(pg_temp.read_to(:'bot', :'sr') = :m1, 'seen up to the first');
select public.bot_seen(:'k', :'sr', :m2), public.bot_seen(:'k', :'sr', :m1), public.bot_seen(:'k', :'sr', 999999999);
select test.ok(pg_temp.read_to(:'bot', :'sr') = :m2, 'only forwards, and only what is there');

\echo 'inviting'
select public.create_group('Tea', array[:'bot']::uuid[]) as room \gset
select test.expect_error(format('select public.bot_invite(%L, %L, %L)', :'k', :'room', :'p_alice'), 'not an admin');
select public.set_group_admin(:'room', :'bot', true) is not null;
select test.ok(public.bot_invite(:'k', :'room', p_username => '@Alice') = 'invited' and pg_temp.says(:'p_alice', :'room') = 'pending'
  and not exists (select 1 from public.chat_members where chat_id = :'room' and profile_id = :'p_alice'), 'somebody is asked, not put in');
select test.ok((select body like 'Persona invited %' from public.messages where chat_id = :'room' order by id desc limit 1), 'the group sees a line');
select test.ok(public.bot_invite(:'k', :'room', :'p_bob') = 'member', 'is in it already');
select test.expect_error(format('select public.bot_invite(%L, %L, p_username => ''nobodyhere'')', :'k', :'room'), 'person not found');
select test.expect_error(format('select public.bot_invite(%L, %L, %L)', :'k', gen_random_uuid(), :'p_alice'), 'bot is not in this group');
select test.expect_error(format('select public.bot_invite(%L, %L, %L)', 'x', :'room', :'p_alice'), 'invalid bot key');
select set_config('request.jwt.claim.sub', :'alice', true) is not null;
select public.answer_chat_request(:'room', false) is not null;
select test.ok(public.bot_invite(:'k', :'room', :'p_alice') = 'invited' and pg_temp.says(:'p_alice', :'room') = 'declined', 'a no is never told, and nobody is asked twice');
select public.undo_decline_request(:'room') is not null;
select public.answer_chat_request(:'room', true) is not null;
select test.ok(public.bot_invite(:'k', :'room', :'p_alice') = 'member', 'and can still come in');
select set_config('request.jwt.claim.sub', :'who', true) is not null;
select pg_temp.room();
select public.create_bot('otherbot', 'Other')->>'profile_id' as other \gset
select test.expect_error(format('select public.bot_invite(%L, %L, %L)', :'k', :'room', :'other'), 'people add bots');

\echo 'a new group'
select public.bot_new_group(:'k', ' Trip ', :'p_bob') as trip \gset
select test.ok((select creator and role = 'admin' from public.chat_members where chat_id = :'trip' and profile_id = :'p_bob')
  and (select not creator and role = 'admin' from public.chat_members where chat_id = :'trip' and profile_id = :'bot')
  and (select name = 'Trip' from public.chats where id = :'trip'), 'its maker owns it');
select test.ok(public.bot_new_group(:'k', 'Trip', :'p_bob') = :'trip', 'the same one again, not a second');
select test.expect_error(format('select public.bot_new_group(%L, ''Spam'', %L)', :'k', :'p_alice'), 'only for its maker');
select pg_temp.rule_is('bots.invites_per_day', 0);
select test.expect_error(format('select public.bot_invite(%L, %L, %L)', :'k', :'trip', :'p_alice'), 'enough for today');

\echo 'stories, quotes, corrections'
select test.expect_error(format('select public.bot_story(%L, ''Hi'')', :'k'), 'needs approval');
select pg_temp.allow(:'bot');
select public.bot_story(:'k', 'Good morning', p_once => '44444444-4444-4444-8444-444444444444') as story \gset
select test.ok(public.bot_story(:'k', 'Good morning', p_once => '44444444-4444-4444-8444-444444444444') = :story, 'the same story arrives once');
select set_config('request.jwt.claim.sub', :'alice', true) is not null;
select test.ok((select text_body = 'Good morning' and audience = 'everyone' from public.stories where id = :story), 'everyone can see it');
select test.expect_error(format('select public.bot_story(%L)', :'k'), 'write something');
select test.expect_error(format('select public.bot_story(%L, ''a'', ''https://x.supabase.co/storage/v1/object/public/photos/x/1.jpg'')', :'k'), 'photo not found');
select test.expect_error(format('select public.bot_story(%L, ''a'', p_color => ''red'')', :'k'), 'a color looks like');
select public.bot_delete_story(:'k', :story) is not null;
select test.ok(not exists (select 1 from public.stories where id = :story), 'gone');
insert into public.posts (author_id, body, audience) values (:'p_alice', 'A nice day', 'public') returning id as post \gset
insert into public.posts (author_id, body, audience) values (:'p_alice', 'Only for friends', 'friends') returning id as hidden \gset
select public.bot_quote(:'k', :post, 'It is!') as q \gset
select test.ok((select quote_of = :post and body = 'It is!' and author_id = :'bot' and edited_at is null from public.posts where id = :q), 'shared with words');
select test.expect_error(format('select public.bot_quote(%L, %s, ''look'')', :'k', :hidden), 'not for everyone');
select public.bot_edit_post(:'k', :q, 'It really is!') is not null;
select test.ok((select body = 'It really is!' and edited_at is not null from public.posts where id = :q), 'corrected');
select test.expect_error(format('select public.bot_edit_post(%L, %s, ''mine now'')', :'k', :post), 'not from this bot');
select public.bot_set_bio(:'k', ' I am a bot ') is not null;
select test.ok((select bio = 'I am a bot' from public.profiles where id = :'bot'), 'its bio');
select test.expect_error(format('select public.bot_set_bio(%L, repeat(''a'', 161))', :'k'), '160 letters');
rollback;
