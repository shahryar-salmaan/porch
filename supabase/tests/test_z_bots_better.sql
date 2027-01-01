-- 187: polls, comments that arrive once, being called by an edit, room for more bots. Accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
create function pg_temp.rule_is(n int) returns void language sql security definer as $$ insert into porch_private.rules(key, value) values ('bots.per_person', n) on conflict (key) do update set value = excluded.value $$;
create function pg_temp.room() returns void language sql security definer as $$ delete from porch_private.bot_counts where what <> 'updates' $$;
create function pg_temp.allow(b uuid) returns void language sql security definer as $$ update public.bots set can_post = 'yes' where profile_id = b $$;
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select pg_temp.rule_is(1);
select test.ok(public.my_bot_room() = 1, 'room for one bot');
select public.create_bot('betterbot', 'Better') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select test.ok(public.my_bot_room() = 0, 'full');
select pg_temp.rule_is(0);
select test.ok(public.my_bot_room() = 0, 'never less than nothing');

\echo 'polls'
select public.create_group('Tea', array[:'p_alice', :'bot']::uuid[]) as room \gset
select public.bot_send(:'k', :'room', 'Tea or coffee?', p_poll => '{"options":["Tea","Coffee"]}') as poll \gset
select public.bot_updates(:'k')->>'next' as cur \gset
select public.vote_chat_poll(:poll, '{0}') is not null;
select public.vote_chat_poll(:poll, '{1}') is not null;
select public.bot_updates(:'k', :'cur') as u \gset
select test.ok(jsonb_array_length(:'u'::jsonb->'updates') = 1 and :'u'::jsonb #>> '{updates,0,type}' = 'vote' and :'u'::jsonb #> '{updates,0,choices}' = '[1]'
  and :'u'::jsonb #>> '{updates,0,from,username}' = 'bob' and (:'u'::jsonb #>> '{updates,0,message,id}')::bigint = :poll
  and :'u'::jsonb #> '{updates,0,message,poll,options}' = '[{"text":"Tea","votes":0},{"text":"Coffee","votes":1}]', 'one vote with the newest choice, and how it stands');
select public.vote_chat_poll(:poll, '{}') is not null;
select public.bot_updates(:'k', :'u'::jsonb->>'next') as u \gset
select test.ok(:'u'::jsonb #> '{updates,0,choices}' = '[]' and :'u'::jsonb #>> '{updates,0,message,poll,voters}' = '0', 'a vote taken back');
select public.vote_chat_poll(:poll, '{0}') is not null;
select set_config('request.jwt.claim.sub', :'alice', true) is not null;
select public.vote_chat_poll(:poll, '{0}') is not null;
select public.bot_poll(:'k', :poll) as r \gset
select test.ok(:'r'::jsonb #>> '{options,0,votes}' = '2' and :'r'::jsonb #> '{options,1,people}' = '[]' and not (:'r'::jsonb->>'ended')::boolean
  and (select array_agg(x->>'username') = '{alice,bob}' from jsonb_array_elements(:'r'::jsonb #> '{options,0,people}') x), 'the result with who picked what');
select test.ok((public.bot_poll(:'k', :poll, true)->>'ended')::boolean, 'ended');
select test.expect_error(format('select public.vote_chat_poll(%s, ''{1}'')', :poll), 'poll_ended');
insert into public.messages (chat_id, sender_id, body, poll) values (:'room', :'p_alice', 'Mine', '{"options":["A","B"]}') returning id as hers \gset
select test.expect_error(format('select public.bot_poll(%L, %s)', :'k', :hers), 'not a poll of this bot');
select test.expect_error(format('select public.bot_poll(%L, %s)', 'x', :poll), 'invalid bot key');
select public.bot_updates(:'k', :'u'::jsonb->>'next') as u \gset
select test.ok((select x #>> '{message,poll,options,1,text}' = 'B' from jsonb_array_elements(:'u'::jsonb->'updates') x where x->>'type' = 'message'), 'the choices of a poll somebody makes');

\echo 'called by an edit, and not called any more'
insert into public.posts (author_id, body) values (:'p_alice', 'A nice day') returning id as post \gset
insert into public.comments (post_id, author_id, body) values (:post, :'p_alice', 'hello') returning id as c1 \gset
select public.bot_updates(:'k', :'u'::jsonb->>'next')->>'next' as cur \gset
select test.expect_error(format('select public.bot_comment(%L, %s, ''hi'')', :'k', :post), 'nobody called the bot there');
update public.comments set body = 'hello @betterbot' where id = :c1;
update public.comments set body = 'hello @betterbot!' where id = :c1;
select public.bot_updates(:'k', :'cur') as u \gset
select test.ok(jsonb_array_length(:'u'::jsonb->'updates') = 1 and :'u'::jsonb #>> '{updates,0,type}' = 'mention' and (:'u'::jsonb #>> '{updates,0,comment,id}')::bigint = :c1, 'called once by an edit');
select public.bot_comment(:'k', :post, 'Hi!', '22222222-2222-4222-8222-222222222222', :c1) as a1 \gset
select test.ok(public.bot_comment(:'k', :post, 'Hi!', '22222222-2222-4222-8222-222222222222', :c1) = :a1
  and (select count(*) = 1 from public.comments where post_id = :post and author_id = :'bot'), 'the same comment arrives once');
select pg_temp.room();
select public.bot_comment(:'k', :post, 'the older way') as a2 \gset
select test.ok(:a2 > :a1, 'without a mark it works as before');
insert into public.comments (post_id, author_id, body) values (:post, :'p_alice', 'and @betterbot?') returning id as c2 \gset
update public.comments set body = 'and?' where id = :c2;
insert into public.comments (post_id, author_id, body, reply_to) values (:post, :'p_alice', '@betterbot thanks', :a2) returning id as c3 \gset
update public.comments set body = 'thanks' where id = :c3;
select public.bot_updates(:'k', :'u'::jsonb->>'next') as u \gset
select test.ok(jsonb_array_length(:'u'::jsonb->'updates') = 1 and :'u'::jsonb #>> '{updates,0,type}' = 'reply', 'the name taken out again: nothing, or still an answer');
update public.posts set body = 'A nice day, @betterbot' where id = :post;
select public.bot_updates(:'k', :'u'::jsonb->>'next') as u \gset
select test.ok(:'u'::jsonb #>> '{updates,0,type}' = 'mention' and :'u'::jsonb #>> '{updates,0,comment}' is null, 'a post too');
select pg_temp.allow(:'bot');
select public.bot_post(p_key => :'k', p_once => '33333333-3333-4333-8333-333333333333', p_text => 'Good morning') as p1 \gset
select test.ok(public.bot_post(p_key => :'k', p_once => '33333333-3333-4333-8333-333333333333', p_text => 'Good morning') = :p1, 'the same post arrives once');
select test.ok(public.bot_create_post(:'k', 'old') > :p1 and public.bot_post(:'k', 'older') > :p1, 'the older ways');
select test.expect_error('select * from porch_private.bot_once', 'permission denied');
reset role;
update porch_private.bot_once set at = now() - interval '2 days';
select porch_private.tidy_daily();
select test.ok(not exists (select 1 from porch_private.bot_once), 'marks are kept a day');
delete from public.profiles where id = :'p_alice';
select test.ok(not exists (select 1 from public.messages where id = :poll and poll->'votes' ? :'p_alice'), 'a deleted profile takes its votes with it');
rollback;
