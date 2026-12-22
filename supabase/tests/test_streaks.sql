-- 064: friendship streaks count days when both people wrote.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') and blocked in (:'p_bob', :'p_alice');
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.start_direct_chat(:'p_alice') as chat \gset
reset role;
-- a first message starts the record; both writing today makes day 1
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_bob', 'hi'), (:'chat', :'p_alice', 'hey');
select test.ok((select days = 1 from public.chat_streaks where chat_id = :'chat'), 'both wrote today: day 1');
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_bob', 'more');
select test.ok((select days = 1 from public.chat_streaks where chat_id = :'chat'), 'more messages the same day change nothing');
-- pretend the last two days counted, and today nobody has written yet
update public.chat_streaks set days = 2, streak_day = (now() at time zone 'Asia/Dhaka')::date - 1,
  a_day = (now() at time zone 'Asia/Dhaka')::date - 1, b_day = (now() at time zone 'Asia/Dhaka')::date - 1 where chat_id = :'chat';
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_bob', 'today');
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select days = 2 and not today_done from public.my_streaks() where chat_id = :'chat'), 'only one wrote today: still 2, not done');
reset role;
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_alice', 'me too');
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select days = 3 and today_done from public.my_streaks() where chat_id = :'chat'), 'both wrote today: three days');
reset role;
-- a missed day starts again from 1
update public.chat_streaks set streak_day = (now() at time zone 'Asia/Dhaka')::date - 3,
  a_day = (now() at time zone 'Asia/Dhaka')::date - 3, b_day = (now() at time zone 'Asia/Dhaka')::date - 3 where chat_id = :'chat';
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_alice', 'back'), (:'chat', :'p_bob', 'yes');
select test.ok((select days = 1 and best = 3 from public.chat_streaks where chat_id = :'chat'), 'a missed day starts again; the best is kept');
set role authenticated;
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists (select 1 from public.my_streaks() where chat_id = :'chat'), 'other people cannot see it');
select test.expect_error(format($$update public.chat_streaks set days = 100 where chat_id = %L$$, :'chat'), 'permission denied');
reset role;
rollback;
