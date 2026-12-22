-- 073: higher limits, and 0 turns a limit off.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice') and blocked in (:'p_bob', :'p_alice');
select test.ok(public.rule('messages.per_minute') = 120, 'messages: 120 a minute by default');
select count(*) + 3 as lim from public.messages where created_at > now() - interval '1 minute' and sender_id = :'p_bob' \gset
insert into porch_private.rules (key, value) values ('messages.per_minute', :lim) on conflict (key) do update set value = :lim;
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.start_direct_chat(:'p_alice') as chat \gset
insert into public.messages (chat_id, sender_id, body) select :'chat', :'p_bob', 'hi ' || i from generate_series(1, 3) i;
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body) values (%L, %L, 'one too many')$$, :'chat', :'p_bob'), 'rate_limited');
reset role;
update porch_private.rules set value = 0 where key = 'messages.per_minute';
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.messages (chat_id, sender_id, body) select :'chat', :'p_bob', 'more ' || i from generate_series(1, 10) i;
select test.ok(true, '0 = no limit');
reset role;
rollback;
