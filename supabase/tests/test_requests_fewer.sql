-- One request for "I'm here", and one for everything a push needs (migration 125).
\set ON_ERROR_STOP 1
\set QUIET 1
\pset tuples_only on
\pset format unaligned
set client_min_messages = warning;
begin;
select po.owner_id as a_alice from public.profile_owners po join public.profiles p on p.id = po.profile_id where p.username = 'alice' \gset
select profile_id as p_alice from public.profile_owners where owner_id = :'a_alice' and is_main \gset
select po.owner_id as a_other, po.profile_id as p_other from public.profile_owners po join public.profiles p on p.id = po.profile_id
 where po.is_main and po.owner_id <> :'a_alice' and not p.is_bot and not p.is_page order by p.username limit 1 \gset
delete from public.friendships where :'p_alice' in (requester, addressee) and :'p_other' in (requester, addressee);
delete from public.blocks where :'p_alice' in (blocker, blocked) and :'p_other' in (blocker, blocked);
delete from public.banned_accounts where owner_id in (:'a_alice', :'a_other');
update public.profiles set status_visibility = 'friends', status = 'auto' where id in (:'p_alice', :'p_other');
delete from public.presence;
insert into public.presence (user_id, state) values (:'p_other', 'dnd');

select set_config('request.jwt.claim.sub', :'a_alice', true);
set local role authenticated;
select test.ok((select count(*) = 1 and bool_and(user_id = :'p_alice' and state = 'online' and ago < 5) from public.im_here(:'p_alice', 'online', repeat('x', 80))),
  'you are here; somebody who only shows friends is not in the answer');
select test.ok((select char_length(activity) from public.presence where user_id = :'p_alice') = 60, 'what you are doing is cut to fit');
do $$ begin
  perform public.im_here((select user_id from (select profile_id as user_id from public.profile_owners) x limit 0), 'online', '');
end $$;
select set_config('t.other', :'p_other', true);
do $$ begin
  perform public.im_here(current_setting('t.other')::uuid, 'online', '');
  raise exception 'spoke for somebody else';
exception when insufficient_privilege then null; end $$;
do $$ begin
  perform public.push_message_facts(1);
  raise exception 'phone addresses were readable';
exception when insufficient_privilege then null; end $$;
do $$ begin
  perform public.push_person_facts(current_setting('t.other')::uuid);
  raise exception 'phone addresses were readable';
exception when insufficient_privilege then null; end $$;
reset role;
insert into public.friendships (requester, addressee, status) values (:'p_alice', :'p_other', 'accepted');
set local role authenticated;
select test.ok((select state = 'dnd' from public.im_here() where user_id = :'p_other'), 'a friend is seen, and only looking changes nothing');
reset role;
alter table public.presence disable trigger user;
update public.presence set updated_at = now() - interval '2 minutes' where user_id = :'p_other';
alter table public.presence enable trigger user;
set local role authenticated;
select test.ok(not exists (select from public.im_here() where user_id = :'p_other'), 'gone for two minutes: not here');
reset role;
select set_config('request.jwt.claim.sub', '', true);

-- pushes
alter table public.messages disable trigger user;
alter table public.chat_members disable trigger user;
delete from public.push_devices where owner_id in (:'a_alice', :'a_other');
insert into public.push_devices (owner_id, token) values (:'a_other', 'phone-one-of-other-aaaa'), (:'a_other', 'phone-two-of-other-aaaa'), (:'a_alice', 'phone-of-alice-aaaaaaaaa');
update public.account_settings set active_profile = null where owner_id in (:'a_alice', :'a_other');
insert into public.chats (kind, name) values ('group', 'Test') returning id as chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'chat', :'p_alice'), (:'chat', :'p_other');
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'p_alice', 'hello') returning id as msg \gset
create function pg_temp.reach(m bigint) returns int language sql as $$ select coalesce(sum(jsonb_array_length(x -> 'phones')), 0)::int from jsonb_array_elements(public.push_message_facts(m) -> 'people') x $$;
select test.ok(pg_temp.reach(:msg) = 2, 'both phones of the other person, not the writer');
select test.ok((select f -> 'chat' ->> 'name' = 'Test' and f -> 'sender' ->> 'username' = 'alice' and (f -> 'people' -> 0 ->> 'mentioned') = 'false' from public.push_message_facts(:msg) f), 'the chat and the writer come with it');
update public.chat_members set muted_until = 'infinity' where chat_id = :'chat' and profile_id = :'p_other';
select test.ok(pg_temp.reach(:msg) = 0, 'muted: quiet');
delete from public.mentions where message_id = :msg;
insert into public.mentions (mentioned, author, message_id) values (:'p_other', :'p_alice', :msg);
select test.ok(pg_temp.reach(:msg) = 2, 'a mention gets past a mute');
insert into public.ignored_chats (profile_id, chat_id) values (:'p_other', :'chat');
select test.ok(pg_temp.reach(:msg) = 0, 'ignored: quiet, even for a mention');
select test.ok(public.push_person_facts(:'p_other', :'p_alice', :'chat') is null, 'and no reactions from there');
select test.ok(jsonb_array_length(public.push_person_facts(:'p_other', :'p_alice') -> 'phones') = 2, 'other news still arrives');
delete from public.ignored_chats where chat_id = :'chat';
insert into public.blocks (blocker, blocked) values (:'p_other', :'p_alice');
select test.ok(pg_temp.reach(:msg) = 0, 'blocked: quiet');
delete from public.blocks where blocker = :'p_other' and blocked = :'p_alice';
update public.chat_members set request_state = 'pending' where chat_id = :'chat' and profile_id = :'p_other';
select test.ok(pg_temp.reach(:msg) = 0, 'not accepted yet: quiet');
update public.chat_members set request_state = 'open' where chat_id = :'chat' and profile_id = :'p_other';
insert into public.account_settings (owner_id, active_profile) values (:'a_other', :'p_alice') on conflict (owner_id) do update set active_profile = excluded.active_profile;
select test.ok(public.push_person_facts(:'p_other') is null and pg_temp.reach(:msg) = 0, 'using another profile: quiet');
update public.account_settings set active_profile = :'p_other' where owner_id = :'a_other';
insert into public.banned_accounts (owner_id, until) values (:'a_other', now() + interval '1 day');
select test.ok(public.push_person_facts(:'p_other') is null and pg_temp.reach(:msg) = 0, 'banned: quiet');
update public.banned_accounts set until = now() - interval '1 day' where owner_id = :'a_other';
select test.ok(pg_temp.reach(:msg) = 2, 'a ban that is over does not count');
rollback;
