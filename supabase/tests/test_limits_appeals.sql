-- 178: limits with a reason, and appeals.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('li_o@test', '{"username":"lio","display_name":"O"}'), ('li_m@test', '{"username":"lim","display_name":"M"}'), ('li_n@test', '{"username":"lin","display_name":"N"}'), ('li_p@test', '{"username":"lip","display_name":"P"}');
select id as o from auth.users where email = 'li_o@test' \gset
select id as m from auth.users where email = 'li_m@test' \gset
select id as n from auth.users where email = 'li_n@test' \gset
select id as p from auth.users where email = 'li_p@test' \gset
select id as pp from public.profiles where username = 'lip' \gset
select id as pm from public.profiles where username = 'lim' \gset
delete from public.staff_roles;
insert into public.staff_roles (owner_id, role) values (:'o', 'owner'), (:'m', 'moderator'), (:'n', 'support');
-- 194: answering appeals is a power of its own, which a moderator doesn't have by itself
select test.ok(not 'appeals.handle' = any (public.role_permissions('moderator')) and 'appeals.handle' = any (public.role_permissions('admin')), 'the usual ones');
update public.staff_roles set extra = '{appeals.handle}' where role <> 'owner';
select test.ok(not has_table_privilege('authenticated', 'public.appeals', 'select') and not has_function_privilege('anon', 'public.my_limits()', 'execute'), 'closed');
set role authenticated;
select set_config('request.jwt.claim.sub', :'p', false);
select test.expect_error(format('select public.limit_person(%L, true, false, false, 3, %L)', :'pm', 'x'), 'not_allowed');
select test.expect_error($$select public.staff_appeals()$$, 'not_allowed');
select test.expect_error($$select public.send_appeal(null, 'please look again')$$, 'appeal_over');
select set_config('request.jwt.claim.sub', :'m', false);
select test.expect_error(format('select public.limit_person(%L, true, false, false, 3)', :'pp'), 'reason_needed');
select test.expect_error(format('select public.limit_person(%L, true, false, false, 0, %L)', :'pp', 'x'), 'bad_choice');
select public.limit_person(:'pp', true, false, true, 3, 'Adverts to strangers');
select set_config('request.jwt.claim.sub', :'p', false);
select test.ok((select l ->> 'kind' = 'limit' and l ->> 'messages' = 'true' and l ->> 'comments' = 'false' and l ->> 'why' = 'Adverts to strangers' and l -> 'appeal' = 'null' from (select public.my_limits() -> 0 l) x), 'P sees what and why');
select test.ok(not exists (select 1 from public.restrictions), 'not the row for staff');
select test.ok((select body like 'You can''t send messages or post for 3 days.%Adverts%' from public.notices where profile_id = :'pp' order by id desc limit 1), 'and is told');
select test.expect_error($$insert into public.posts (author_id, body) values (public.me(), 'x')$$, 'row-level security');
select test.expect_error($$insert into public.stories (profile_id, text_body, bg) values (public.me(), 'x', 'a')$$, 'row-level security');
select test.expect_error(format('select public.send_appeal(%L, %L)', :'pp', 'no'), 'appeal_words');
select test.expect_error(format('select public.send_appeal(%L, %L)', :'pm', 'please look again'), 'not_allowed');
select public.send_appeal(:'pp', 'It was my own shop, please look again');
select test.expect_error(format('select public.send_appeal(%L, %L)', :'pp', 'please look again'), 'appeal_sent');
select test.ok(public.my_limits() -> 0 -> 'appeal' ->> 'status' = 'open', 'waiting');
select set_config('request.jwt.claim.sub', :'m', false);
select id as a1 from public.staff_appeals() \gset
select test.ok((select not can_answer from public.staff_appeals()), 'M decided it, so someone else answers');
select test.ok((public.staff_waiting() ->> 'appeals')::int = 0, 'so it does not wait for M');
select test.expect_error(format('select public.answer_appeal(%s, true)', :a1), 'appeal_own');
select set_config('request.jwt.claim.sub', :'n', false);
select test.ok((public.admin_overview() ->> 'open_appeals')::int = 1, 'counted');
select test.ok((public.staff_waiting() ->> 'appeals')::int = 1, 'and waits for N');
select test.expect_error(format('select public.answer_appeal(%s, false)', :a1), 'reason_needed');
select public.answer_appeal(:a1, true, 'Sorry about that.');
select test.expect_error(format('select public.answer_appeal(%s, true)', :a1), 'appeal_done');
select test.ok(exists (select 1 from public.staff_appeals(true) where status = 'accepted' and answered_by = 'lin'), 'done');
select set_config('request.jwt.claim.sub', :'p', false);
select test.ok(public.my_limits() = '[]'::jsonb, 'lifted');
insert into public.posts (author_id, body) values (public.me(), 'free again');
-- a suspension, and an appeal that is declined
select set_config('request.jwt.claim.sub', :'o', false);
select public.suspend_profile_owner(:'pp', 'Rude', 7);
select set_config('request.jwt.claim.sub', :'p', false);
select public.send_appeal(null, 'I was not rude at all');
select set_config('request.jwt.claim.sub', :'o', false);
select id as a2 from public.staff_appeals() \gset
select test.ok((select kind = 'suspension' and can_answer from public.staff_appeals()), 'the owner may answer about their own decision');
select public.answer_appeal(:a2, false, 'We read it again.');
select set_config('request.jwt.claim.sub', :'p', false);
select test.ok((select l ->> 'kind' = 'suspension' and l -> 'appeal' ->> 'status' = 'declined' and l -> 'appeal' ->> 'answer' = 'We read it again.' from (select public.my_limits() -> 0 l) x), 'it stays, with the answer');
select test.expect_error($$select public.send_appeal(null, 'please look again')$$, 'appeal_sent');
-- a ban for good: moderators don't even see it
select set_config('request.jwt.claim.sub', :'o', false);
select public.ban_profile_owner(:'pp', 'Fraud');
select set_config('request.jwt.claim.sub', :'p', false);
select public.send_appeal(null, 'That was somebody else');
select set_config('request.jwt.claim.sub', :'o', false);
select public.set_staff_powers(:'pm', null);
select set_config('request.jwt.claim.sub', :'m', false);
select test.ok(not exists (select 1 from public.staff_appeals()) and (public.staff_waiting() ->> 'appeals')::int = 0, 'without the power there is nothing to see');
select test.expect_error('select public.answer_appeal(1, true)', 'not_allowed');
-- somebody who can't ban anyone can still say yes to an appeal
select set_config('request.jwt.claim.sub', :'n', false);
select test.expect_error(format('select public.unban_profile_owner(%L)', :'pp'), 'not_allowed');
select public.answer_appeal((select id from public.staff_appeals()), true);
select set_config('request.jwt.claim.sub', :'o', false);
select test.ok(exists (select 1 from public.audit_log where action = 'user.unbanned' and target_profile = :'pp'), 'and it is logged');
select test.ok(not public.profile_is_banned(:'pp'), 'not banned any more');
-- the older way tells nothing that was meant for staff
select public.limit_person(:'pp', true, false, false, null, 'told');
select public.set_restrictions(:'pp', true, false, false, 2, 'secret note');
select set_config('request.jwt.claim.sub', :'p', false);
select test.ok(public.my_limits() -> 0 ->> 'why' = '', 'no secret notes');
reset role;
rollback;
