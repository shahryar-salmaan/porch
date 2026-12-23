-- 096: removing messages and reactions, and opening files, only as the owner inside an investigation.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select id as p_alice from public.profiles where username = 'alice' \gset
insert into public.chats (kind, name) values ('group', 'case 096') returning id as c \gset
insert into public.chats (kind, name) values ('group', 'other 096') returning id as c2 \gset
insert into public.chat_members (chat_id, profile_id) values (:'c', :'p_alice'), (:'c2', :'p_alice');
alter table public.messages disable trigger user;
insert into public.messages (chat_id, sender_id, body) values (:'c', :'p_alice', 'send me your bkash pin') returning id as m \gset
insert into public.messages (chat_id, sender_id, body, image_url) values (:'c', :'p_alice', '', 'chat-media/' || :'p_alice' || '/' || :'c' || '/a.jpg') returning id as mp \gset
insert into public.messages (chat_id, sender_id, body, image_url) values (:'c2', :'p_alice', '', 'chat-media/' || :'p_alice' || '/' || :'c2' || '/b.jpg');
alter table public.messages enable trigger user;
insert into public.message_reactions (message_id, profile_id, emoji) values (:'mp', :'p_alice', 'haha');
insert into storage.objects (bucket_id, name) values ('chat-media', :'p_alice' || '/' || :'c' || '/a.jpg'), ('chat-media', :'p_alice' || '/' || :'c2' || '/b.jpg');
select jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text as fresh \gset

set role authenticated;
-- an admin, even with a fresh code, gets nothing
select set_config('request.jwt.claim.sub', :'adam', false), set_config('request.jwt.claims', :'fresh', false);
select test.expect_error(format($$select public.owner_remove_message(%s, 'checking a scam report')$$, :'m'), 'not_allowed');
select test.expect_error(format($$select public.owner_remove_reaction(%s, %L, 'checking a scam report')$$, :'mp', :'p_alice'), 'not_allowed');
select test.expect_error(format($$select * from public.owner_investigate_media(%L, 'checking a scam report')$$, :'c'), 'not_allowed');
select test.expect_error(format($$select * from public.owner_investigate_reactions(%L, 'checking a scam report')$$, :'c'), 'not_allowed');
select test.expect_error(format($$select * from public.owner_removed_messages(%L, 'checking a scam report')$$, :'p_alice'), 'not_allowed');
select test.expect_error($$select * from public.owner_top_chatters(7)$$, 'not_allowed');
select test.ok(not public.owner_investigating_file(:'p_alice' || '/' || :'c' || '/a.jpg'), 'an admin opens no chat files');
-- the owner needs a code and a reason
select set_config('request.jwt.claim.sub', :'owner', false), set_config('request.jwt.claims', '{}', false);
select test.expect_error(format($$select public.owner_remove_message(%s, 'checking a scam report')$$, :'m'), 'recent_verification_required');
select set_config('request.jwt.claims', :'fresh', false);
select test.expect_error(format($$select public.owner_remove_message(%s, '')$$, :'m'), 'reason_required');
select test.expect_error($$select * from public.message_removals$$, 'permission denied');
-- files open only after looking into that chat, and only that chat's
select test.ok((select count(*) from storage.objects where bucket_id = 'chat-media' and name like '%.jpg' and name like '%' || :'c' || '%') = 0, 'no file before an investigation');
select test.ok((select photos[1] from public.owner_investigate_media(:'c', 'checking a scam report')) = 'chat-media/' || :'p_alice' || '/' || :'c' || '/a.jpg', 'the chat''s photos are listed');
select test.ok(public.owner_investigating_file(:'p_alice' || '/' || :'c' || '/a.jpg'), 'then its file opens');
select test.ok(not public.owner_investigating_file(:'p_alice' || '/' || :'c2' || '/b.jpg'), 'another chat''s file does not');
select set_config('request.jwt.claims', '{}', false);
select test.ok(not public.owner_investigating_file(:'p_alice' || '/' || :'c' || '/a.jpg'), 'nor without a fresh code');
select set_config('request.jwt.claims', :'fresh', false);
-- reactions, then the message
select test.ok((select count(*) from public.owner_investigate_reactions(:'c', 'checking a scam report')) = 1, 'reactions are listed');
select public.owner_remove_reaction(:'mp', :'p_alice', 'checking a scam report');
select test.ok((select count(*) from public.owner_investigate_reactions(:'c', 'checking a scam report')) = 0, 'and can be removed');
select public.owner_remove_message(:'m', 'checking a scam report');
select public.owner_remove_message(:'m', 'checking a scam report');   -- twice does nothing more
select test.ok((select body from public.owner_removed_messages(:'p_alice', 'checking a scam report')) = 'send me your bkash pin', 'the owner sees what was removed');
select test.ok((select count(*) from public.owner_top_chatters(7) where username = 'alice') = 1, 'the top list counts messages');
reset role;
select test.ok((select deleted_at is not null and body = '' from public.messages where id = :'m'), 'the message is gone from the chat');
select test.ok((select count(*) from public.audit_log where action = 'chat.message_removed' and target_profile = :'p_alice') = 1, 'logged once');
select test.ok(not exists (select 1 from public.audit_log where details::text like '%bkash pin%'), 'its words are not in the log admins read');
select set_config('request.jwt.claims', '{}', false);
rollback;
