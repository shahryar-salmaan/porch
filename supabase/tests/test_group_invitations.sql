-- 193: who isn't your friend is asked first; everyone in a group can add people unless an admin wants to say yes; pages.
begin;
select id as u_alice from auth.users where email = 'alice@test' \gset
select id as u_bob from auth.users where email = 'bob@test' \gset
select id as u_carol from auth.users where email = 'carol@test' \gset
select id as alice from public.profiles where username = 'alice' \gset
select id as bob from public.profiles where username = 'bob' \gset
select id as carol from public.profiles where username = 'carol' \gset
delete from public.friendships where (requester, addressee) in ((:'alice', :'carol'), (:'carol', :'alice'), (:'bob', :'carol'), (:'carol', :'bob'), (:'alice', :'bob'), (:'bob', :'alice'));
insert into public.friendships (requester, addressee, status) values (:'alice', :'bob', 'accepted');
delete from public.blocks;
update public.profiles set message_privacy = 'everyone' where id in (:'alice', :'bob', :'carol');
create function pg_temp.said(g uuid) returns text language sql security definer as $$ select body from public.messages where chat_id = g order by id desc limit 1 $$;
create function pg_temp.row(g uuid, p uuid) returns text language sql security definer as $$
  select answer || case when taken_back then '-' else '' end from porch_private.group_invites where chat_id = g and profile_id = p $$;
create function pg_temp.inside(g uuid, p uuid) returns boolean language sql security definer as $$ select exists (select 1 from public.chat_members where chat_id = g and profile_id = p) $$;
set role authenticated;

select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.create_group('Roof', array[:'bob', :'carol']::uuid[]) as g \gset
select test.ok(pg_temp.inside(:'g', :'bob') and not pg_temp.inside(:'g', :'carol') and pg_temp.row(:'g', :'carol') = 'pending', 'a friend comes in, the other is invited');
insert into public.messages (chat_id, sender_id, body) values (:'g', :'alice', 'secret plans @carol');
select test.ok((select count(*) = 1 and bool_and(not asked) from public.group_invited(:'g')), 'the group sees who is invited');
select test.ok((select member_count from public.my_chats() where id = :'g') = 2, 'who is invited is not counted');
select test.expect_error('select * from porch_private.group_invites', 'permission denied');

-- carol sees the invitation, and nothing of the group
select set_config('request.jwt.claim.sub', :'u_carol', false);
select test.ok((select request_state = 'pending' and kind = 'group' and name = 'Roof' and last_body like '% invited you to this group' and unread = 0 and last_sender = :'alice' from public.my_chats() where id = :'g'), 'it stands among the requests');
select test.ok((public.my_chats_since('{}')->'rows') @> jsonb_build_array(jsonb_build_object('id', :'g')), 'and in what changed');
select test.ok(not exists (select 1 from public.messages where chat_id = :'g') and not exists (select 1 from public.chat_members where chat_id = :'g') and not exists (select 1 from public.chats where id = :'g'), 'nothing can be read before yes');
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body) values (%L, %L, 'hi')$$, :'g', :'carol'), 'row-level security');
select test.ok((public.group_invite(:'g')->'by'->>'id') = :'alice' and (public.group_invite(:'g')->>'count') = '2' and jsonb_array_length(public.group_invite(:'g')->'members') = 2, 'who asks, and who is in it');
select test.ok(not exists (select 1 from public.group_invited(:'g')), 'who else is invited is for members');
select test.expect_error(format($$select public.add_group_member(%L, %L)$$, :'g', :'carol'), 'not_allowed');

-- no: quiet, and it can be undone
select public.answer_chat_request(:'g', false);
select test.ok(not exists (select 1 from public.my_chats() where id = :'g') and exists (select 1 from public.declined_requests() where id = :'g' and other_name = 'Roof'), 'declined');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.ok((select count(*) from public.group_invited(:'g')) = 1, 'the group is not told');
select public.take_back_invite(:'g', :'carol');
select public.add_group_member(:'g', :'carol');
select test.ok(pg_temp.row(:'g', :'carol') = 'declined', 'who said no is not asked again');
select set_config('request.jwt.claim.sub', :'u_carol', false);
select public.undo_decline_request(:'g');
select test.ok(exists (select 1 from public.my_chats() where id = :'g' and request_state = 'pending'), 'undone');
-- yes
select public.answer_chat_request(:'g', true);
select test.ok(pg_temp.inside(:'g', :'carol') and pg_temp.row(:'g', :'carol') is null and pg_temp.said(:'g') like '% joined the group', 'in the group');
select test.ok((select unread from public.my_chats() where id = :'g') = 0 and (select count(*) from public.my_chats() where id = :'g') = 1, 'nothing old counts as new');

-- a member who isn't an admin
select public.leave_chat(:'g');
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.add_group_member(:'g', :'carol');
select test.ok(pg_temp.row(:'g', :'carol') = 'pending' and pg_temp.said(:'g') like '% invited %', 'everyone can add people');
select test.expect_error(format($$select public.take_back_invite(%L, %L)$$, :'g', :'carol'), 'not_group_admin');
select test.expect_error(format($$select public.set_group_approval(%L, true)$$, :'g'), 'not_group_admin');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.take_back_invite(:'g', :'carol');
select set_config('request.jwt.claim.sub', :'u_carol', false);
select test.ok(not exists (select 1 from public.my_chats() where id = :'g') and public.group_invite(:'g') is null, 'taken back');
select test.expect_error(format($$select public.answer_chat_request(%L, true)$$, :'g'), 'invite_gone');

-- an admin wants to say yes first
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.set_group_approval(:'g', true);
select test.ok((select add_approval from public.chats where id = :'g') and pg_temp.said(:'g') like '% turned on approval for new people', 'approval on');
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.add_group_member(:'g', :'carol');
select test.ok(pg_temp.row(:'g', :'carol') = 'asked' and pg_temp.said(:'g') like '% asked to add %', 'asked');
select test.expect_error(format($$select public.answer_group_add(%L, %L, true)$$, :'g', :'carol'), 'not_group_admin');
select set_config('request.jwt.claim.sub', :'u_carol', false);
select test.ok(not exists (select 1 from public.my_chats() where id = :'g') and public.group_invite(:'g') is null, 'the person knows nothing yet');
select test.expect_error(format($$select public.answer_chat_request(%L, true)$$, :'g'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.ok((select asked and by_name is not null from public.group_invited(:'g')), 'the admin sees who asks');
select public.answer_group_add(:'g', :'carol', false);
select test.ok(pg_temp.row(:'g', :'carol') is null, 'no');
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.add_group_member(:'g', :'carol');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.answer_group_add(:'g', :'carol', true);
select test.ok(pg_temp.row(:'g', :'carol') = 'pending' and not pg_temp.inside(:'g', :'carol'), 'yes: and carol is asked herself');

-- pages: straight to the inbox, but no ringing before the page wrote
reset role;
update public.profiles set is_page = true where id = :'carol';
delete from public.chats where direct_key = least(:'bob', :'carol') || ':' || greatest(:'bob', :'carol');
set role authenticated;
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.start_direct_chat(:'carol') as d \gset
insert into public.messages (chat_id, sender_id, body) values (:'d', :'bob', 'are you open today?'), (:'d', :'bob', 'and tomorrow?');
select test.expect_error(format($$select public.start_call(%L)$$, :'d'), 'call_cant');
select set_config('request.jwt.claim.sub', :'u_carol', false);
select test.ok((select request_state from public.my_chats() where id = :'d') = 'open', 'a page gets it in its inbox');
rollback;
