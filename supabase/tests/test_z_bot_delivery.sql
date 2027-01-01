-- Fixture accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as person from public.profiles where username = 'bob' \gset
select id as other from public.profiles where username = 'alice' \gset
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.create_bot('deliverytestbot','Example') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select public.create_group('Sample', array[:'other', :'bot']::uuid[]) as room \gset
select public.bot_updates(:'k')->>'next' as cur \gset
select public.bot_send(:'k', :'room', 'Fixture') as m \gset
insert into public.message_reactions(message_id,profile_id,emoji) values (:m, :'person','🔥');
update public.message_reactions set emoji='🔥' where message_id=:m;
select public.bot_updates(:'k', :'cur') as page \gset
select test.ok(jsonb_array_length(:'page'::jsonb->'updates')=1, 'B39 identical reaction does not notify twice');
update public.message_reactions set emoji='👍' where message_id=:m;
select public.bot_updates(:'k', :'page'::jsonb->>'next') as page \gset
select test.ok(:'page'::jsonb#>>'{updates,0,emoji}'='👍','changed emoji is delivered');

-- Lost response, smaller retry, and an older ID appearing afterwards.
select public.bot_updates(:'k')->>'next' as cur \gset
insert into public.messages(chat_id,sender_id,body) values (:'room',:'person','first'),(:'room',:'person','second');
update public.message_reactions set emoji='🔥' where message_id=:m;
update public.message_reactions set emoji='👍' where message_id=:m;
select public.bot_updates(:'k',:'cur',4) as lost \gset
select test.ok(jsonb_array_length(:'lost'::jsonb->'updates')=4,'messages and events in one answer');
select public.bot_updates(:'k',:'cur',1) as retry \gset
select test.ok(jsonb_array_length(:'retry'::jsonb->'updates')=1 and (:'retry'::jsonb->>'more')::boolean,'B07 the limit counts both together');
select public.bot_updates(:'k',:'retry'::jsonb->>'next',50) as tail \gset
select test.ok(not (:'tail'::jsonb->>'more')::boolean,'nothing more');
select test.ok((select count(*)=4 and count(distinct event)=4
  from jsonb_array_elements((:'retry'::jsonb->'updates') || (:'tail'::jsonb->'updates')) event),
  'smaller retry did not skip or repeat messages or events');
select test.ok(jsonb_array_length(public.bot_updates(:'k',:'tail'::jsonb->>'next')->'updates')=0,'acknowledged once');

-- Model legacy rows from before the migration and new traffic arriving during the upgrade.
reset role;
select coalesce(max(id),0) || '.0' as old_cursor from public.messages \gset
insert into public.messages(chat_id,sender_id,body) values (:'room',:'person','old') returning id as old_msg \gset
delete from porch_private.bot_mail where bot=:'bot' and message_id=:old_msg;
insert into porch_private.bot_events(bot,kind,person) values (:'bot','follow',:'person'),(:'bot','follow',:'other');
update porch_private.bot_events set receipt=id where bot=:'bot';
set local role authenticated;
insert into public.messages(chat_id,sender_id,body) values (:'room',:'person','new');
select public.bot_updates(:'k',:'old_cursor',1) as first_page \gset
select public.bot_updates(:'k',:'first_page'::jsonb->>'next',50) as last_page \gset
select test.ok((select count(*)=4 and count(distinct event)=4
  from jsonb_array_elements((:'first_page'::jsonb->'updates') || (:'last_page'::jsonb->'updates')) event),
  'legacy cursor drains both streams across cutover');
select test.ok(jsonb_array_length(public.bot_updates(:'k',:'last_page'::jsonb->>'next')->'updates')=0,'legacy backlog complete');

-- A bot that is switched off: what waits longer than three days goes by itself, newer things stay.
reset role;
insert into public.messages(chat_id,sender_id,body) values (:'room',:'person','waits') returning id as waits \gset
insert into public.messages(chat_id,sender_id,body) values (:'room',:'person','too old') returning id as too_old \gset
update porch_private.bot_mail set added_at = now() - interval '4 days' where message_id=:too_old;
select porch_private.tidy_daily();
select test.ok((select array_agg(message_id) = array[:waits::bigint] from porch_private.bot_mail where bot=:'bot' and message_id in (:waits,:too_old)),
  'the daily tidy clears old waiting messages only');
rollback;
