-- 208: a bot hears its maker's own voice messages, alone with them, when switched on. Accounts come from test_core.sql.
begin;
select id as who from auth.users where email = 'bob@test' \gset
select id as other from auth.users where email = 'alice@test' \gset
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.me() as me \gset
select public.create_bot('earbot', 'Ears') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select public.start_direct_chat(:'bot') as chat \gset
reset role;
select profile_id as al from public.profile_owners where owner_id = :'other' order by profile_id limit 1 \gset
create function pg_temp.say(p_chat uuid, p_from uuid, p_folder uuid, p_forwarded boolean) returns bigint language sql security definer as $$
  insert into public.messages (chat_id, sender_id, body, audio_url, audio_ms, forwarded) values (p_chat, p_from, '', 'chat-media/' || p_folder || '/' || p_chat || '/' || gen_random_uuid() || '.m4a', 4000, p_forwarded) returning id $$;
create function pg_temp.file(p bigint) returns text language sql security definer as $$ select substr(audio_url, 12) from public.messages where id = p $$;
-- the bot's maker, somebody else with the same bot, and a group
insert into public.chats (id, kind, name) values ('00000000-0000-4000-8000-00000000e001', 'group', 'Ears'), ('00000000-0000-4000-8000-00000000e002', 'direct', null);
insert into public.chat_members (chat_id, profile_id) select c, p from (values ('00000000-0000-4000-8000-00000000e001'::uuid, :'me'::uuid), ('00000000-0000-4000-8000-00000000e001', :'bot'), ('00000000-0000-4000-8000-00000000e002', :'al'), ('00000000-0000-4000-8000-00000000e002', :'bot')) v(c, p);
select pg_temp.say(:'chat', :'me', :'me', false) as mine, pg_temp.say(:'chat', :'me', :'me', true) as fwd, pg_temp.say('00000000-0000-4000-8000-00000000e001', :'me', :'me', false) as ingroup,
  pg_temp.say('00000000-0000-4000-8000-00000000e002', :'al', :'al', false) as theirs \gset
set local role authenticated;

select test.expect_error(format('select public.bot_hear(%L, %s)', :'k', :mine), 'not switched on');
select test.ok(not public.bot_file_open(:'k', pg_temp.file(:mine)), 'closed at first');
select public.set_bot_app(:'bot', 'voice', true);
select test.ok(public.my_bot_apps(:'bot') = '{voice}', 'the switch is on');
select test.ok(public.bot_hear(:'k', :mine) = jsonb_build_object('voice', 'chat-media/' || pg_temp.file(:mine), 'ms', 4000) and public.bot_file_open(:'k', pg_temp.file(:mine)), 'their own, alone');
select test.expect_error(format('select public.bot_hear(%L, %s)', :'k', m), 'only what your maker') from unnest(array[:fwd, :ingroup, :theirs]::bigint[]) m;
select test.expect_error(format('select public.bot_hear(%L, null)', :'k'), 'only what your maker');
select test.ok(not public.bot_file_open(:'k', pg_temp.file(m)), 'not by its file either') from unnest(array[:fwd, :ingroup, :theirs]::bigint[]) m;
-- 209: in a group only an answer to the bot itself, and only the maker's
reset role;
insert into public.messages (chat_id, sender_id, body) values ('00000000-0000-4000-8000-00000000e001', :'bot', 'hm') returning id as hers \gset
insert into public.messages (chat_id, sender_id, body) values ('00000000-0000-4000-8000-00000000e001', :'me', 'hm') returning id as ours \gset
insert into public.chat_members (chat_id, profile_id) values ('00000000-0000-4000-8000-00000000e001', :'al');
create function pg_temp.answer(p_from uuid, p_to bigint) returns bigint language sql security definer as $$
  insert into public.messages (chat_id, sender_id, body, audio_url, audio_ms, reply_to) values ('00000000-0000-4000-8000-00000000e001', p_from, '', 'chat-media/' || p_from || '/00000000-0000-4000-8000-00000000e001/' || gen_random_uuid() || '.m4a', 4000, p_to) returning id $$;
select pg_temp.answer(:'me', :hers) as toher, pg_temp.answer(:'me', :ours) as tous, pg_temp.answer(:'al', :hers) as alice \gset
set local role authenticated;
select test.ok(public.bot_hear(:'k', :toher) ->> 'ms' = '4000' and public.bot_file_open(:'k', pg_temp.file(:toher)), 'an answer to the bot in a group');
select test.expect_error(format('select public.bot_hear(%L, %s)', :'k', m), 'only what your maker') from unnest(array[:tous, :alice]::bigint[]) m;
-- it is no app to read or write
select test.expect_error(format('select public.bot_my_apps(%L, %L)', :'k', 'voice'), 'not switched on');
select test.expect_error(format('select public.bot_my_apps_save(%L, %L, %L, %L)', :'k', 'voice', 'add', '{}'), 'not switched on');
-- deleted, or switched off again
reset role;
update public.messages set deleted_at = now() where id = :mine;
set local role authenticated;
select test.expect_error(format('select public.bot_hear(%L, %s)', :'k', :mine), 'only what your maker');
reset role;
select pg_temp.say(:'chat', :'me', :'me', false) as again \gset
set local role authenticated;
select test.ok(public.bot_hear(:'k', :again) ->> 'ms' = '4000', 'a new one');
-- somebody else can't switch it on for this bot
select set_config('request.jwt.claim.sub', :'other', true) is not null;
select test.expect_error(format('select public.set_bot_app(%L, %L, true)', :'bot', 'voice'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'who', true) is not null;
select public.set_bot_app(:'bot', 'voice', false);
select test.ok(not public.bot_file_open(:'k', pg_temp.file(:again)), 'off is off');
rollback;
