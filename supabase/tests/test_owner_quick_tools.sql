-- 131: removing in the owner's own chats and from "See as them"; one person's numbers.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select profile_id as p_owner from public.profile_owners where owner_id = :'owner' and is_main \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
insert into public.chats (kind, name) values ('group', 'with owner 131') returning id as c \gset
insert into public.chats (kind, name) values ('group', 'without owner 131') returning id as c2 \gset
insert into public.chats (kind) values ('direct') returning id as c3 \gset
insert into public.chat_members (chat_id, profile_id) values (:'c', :'p_owner'), (:'c', :'p_alice'), (:'c2', :'p_alice'), (:'c2', :'p_carol'), (:'c3', :'p_alice'), (:'c3', :'p_carol');
alter table public.messages disable trigger user;
insert into public.messages (chat_id, sender_id, body) values (:'c', :'p_alice', 'rude words one') returning id as m \gset
insert into public.messages (chat_id, sender_id, body) values (:'c', :'p_alice', 'fine') returning id as mr \gset
insert into public.messages (chat_id, sender_id, body) values (:'c2', :'p_carol', 'rude words two') returning id as m2 \gset
insert into public.messages (chat_id, sender_id, body) values (:'c3', :'p_alice', 'a'), (:'c3', :'p_alice', 'b'), (:'c3', :'p_carol', 'c');
alter table public.messages enable trigger user;
insert into public.message_reactions (message_id, profile_id, emoji) values (:'mr', :'p_alice', 'haha'), (:'m2', :'p_alice', 'haha');
insert into public.posts (author_id, body) values (:'p_alice', 'a post 131') returning id as post \gset
insert into public.comments (post_id, author_id, body) values (:'post', :'p_carol', 'a comment 131') returning id as com \gset
insert into public.notes (profile_id, body) values (:'p_carol', 'rude note') on conflict (profile_id) do update set body = excluded.body;
delete from public.app_time where profile_id = :'p_alice';
insert into public.app_time (profile_id, day, seconds) select :'p_alice', (now() at time zone 'Asia/Dhaka')::date - n, 3600 from generate_series(0, 6) n;
update public.profiles set created_at = now() - interval '40 days' where id = :'p_alice';
select jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text as fresh \gset

set role authenticated;
-- an admin gets none of it, not even with a code
select set_config('request.jwt.claim.sub', :'adam', false), set_config('request.jwt.claims', :'fresh', false);
select test.expect_error(format($$select public.owner_remove_in_chat(%s)$$, :'m'), 'not_allowed');
select test.expect_error(format($$select public.owner_remove_note(%L)$$, :'p_carol'), 'not_allowed');
select test.expect_error(format($$select public.owner_person_stats(%L)$$, :'p_alice'), 'not_allowed');
select test.expect_error($$select * from public.owner_top_posters(7)$$, 'not_allowed');
select test.expect_error($$select porch_private.remove_message(1, 'x')$$, 'permission denied');

-- the owner, in a chat they are in: no code needed
select set_config('request.jwt.claim.sub', :'owner', false), set_config('request.jwt.claims', '{}', false);
select public.owner_remove_in_chat(:'m');
select public.owner_remove_in_chat(:'m');   -- twice does nothing more
select public.owner_remove_in_chat(:'mr', :'p_alice');
select test.expect_error(format($$select public.owner_remove_in_chat(%s)$$, :'m2'), 'not_allowed');
select test.expect_error(format($$select public.owner_remove_in_chat(%s, %L)$$, :'m2', :'p_alice'), 'not_allowed');
reset role;
select test.ok((select deleted_at is not null and body = '' from public.messages where id = :'m'), 'the message is gone');
select test.ok((select deleted_at is null from public.messages where id = :'mr') and not exists (select 1 from public.message_reactions where message_id = :'mr'), 'only the reaction is gone');
select test.ok((select count(*) from public.audit_log where action = 'chat.message_removed' and details->>'message_id' = :'m') = 1, 'logged once');
select test.ok(not exists (select 1 from public.audit_log where details::text like '%rude words%'), 'its words are not in the log admins read');
select test.ok((select count(*) from public.notices where profile_id = :'p_alice' and kind = 'message_removed') = 1, 'the sender is told');

-- the numbers
set role authenticated;
select public.owner_person_stats(:'p_alice') as s \gset
select test.ok((:'s'::json->>'level') = 'very' and (:'s'::json->>'week')::int = 25200 and (:'s'::json->>'days_week')::int = 7, 'time in Porch is added up');
select test.ok(json_array_length(:'s'::json->'by_day') = 14 and (:'s'::json->>'messages')::int >= 3 and (:'s'::json->>'chats')::int >= 2, 'days and messages');
select test.ok(:'s' not like '%carol%', 'and never says whom they write to');
select test.ok((select posts >= 1 from public.owner_top_posters(7) where username = 'alice'), 'the posting list counts posts');
select public.owner_remove_note(:'p_carol');
-- a view: needs the code, and a message only after its chat was opened
select test.expect_error(format($$select public.owner_view_as_remove(gen_random_uuid(), 'message', %s)$$, :'m2'), 'not_allowed');
select set_config('request.jwt.claims', :'fresh', false);
select public.owner_view_as_start(:'p_alice', 'checking a report of threats')->>'session_id' as v \gset
select test.expect_error(format($$select public.owner_view_as_remove(%L, 'message', %s)$$, :'v', :'m2'), 'not_allowed');
select public.owner_view_as_open_chat(:'v', :'c2');
select test.ok(public.owner_view_as_remove(:'v', 'reaction', :'m2', :'p_alice'), 'a reaction from the view');
select test.ok(public.owner_view_as_remove(:'v', 'message', :'m2'), 'a message from the view');
select test.ok(public.owner_view_as_remove(:'v', 'comment', :'com'), 'a comment from the view');
select test.ok(public.owner_view_as_remove(:'v', 'post', :'post'), 'a post from the view');
select test.expect_error(format($$select public.owner_view_as_remove(%L, 'account', 1)$$, :'v'), 'bad_kind');
-- who they chat with: only in an investigation
select public.owner_account_activity(:'p_alice', 'checking a report of threats') as a \gset
select test.ok((select x->>'sent' = '2' and x->>'got' = '1' from json_array_elements(:'a'::json->'top_contacts') x where x->>'username' = 'carol'), 'what they sent, and what came back');
select test.ok((select count(*) from json_array_elements(:'a'::json->'top_groups') x where x->>'name' = 'with owner 131') = 1, 'and the groups they write in');
select public.owner_view_as_end(:'v');
select test.ok(not public.owner_view_as_remove(:'v', 'post', 1), 'nothing after the view ended');
reset role;
select test.ok((select deleted_at is not null from public.messages where id = :'m2') and not exists (select 1 from public.posts where id = :'post')
  and not exists (select 1 from public.notes where profile_id = :'p_carol'), 'all gone');
select test.ok((select count(*) from public.audit_log where action = 'account.view_as_remove' and details->>'session' = :'v') = 4, 'each one logged with the view');
select test.ok(not exists (select 1 from public.notices where body like '%report of threats%'), 'the person never sees the view''s reason');
select set_config('request.jwt.claims', '{}', false);
rollback;
