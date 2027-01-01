-- 194: finer powers, chosen person by person.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('fp_o@test', '{"username":"fpo","display_name":"O"}'), ('fp_m@test', '{"username":"fpm","display_name":"M"}'), ('fp_p@test', '{"username":"fpp","display_name":"P"}');
select id as o from auth.users where email = 'fp_o@test' \gset
select id as m from auth.users where email = 'fp_m@test' \gset
select id as p from auth.users where email = 'fp_p@test' \gset
select id as pp from public.profiles where username = 'fpp' \gset
select id as pm from public.profiles where username = 'fpm' \gset
delete from public.staff_roles;
insert into public.staff_roles (owner_id, role) values (:'o', 'owner'), (:'m', 'moderator');
insert into public.posts (author_id, body) values (:'pp', 'a post') returning id as post \gset
insert into public.comments (post_id, author_id, body) values (:post, :'pp', 'a comment'), (:post, :'pp', 'another') ;
select max(id) as c2, min(id) as c1 from public.comments where post_id = :post \gset
insert into public.chats (kind) values ('direct') returning id as chat \gset
insert into public.messages (chat_id, sender_id, body) values (:'chat', :'pp', 'rude words') returning id as msg \gset
delete from public.reports;
insert into public.reports (reporter, message_id, reported_author, reported_body) values (:'pm', :msg, :'pp', 'rude words') returning id as r1 \gset
insert into public.reports (reporter, comment_id, reported_author, reported_body) values (:'pm', :c1, :'pp', 'a comment') returning id as r2 \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'m', false);
select test.ok((select count(*) from public.mod_reports() where reported_body is not null) = 2 and (select count(*) from public.reports) = 2 and exists (select 1 from public.messages where id = :msg), 'a moderator reads both, as before');
-- the owner takes away: reported messages, comments, numbers; at most 3 days
select set_config('request.jwt.claim.sub', :'o', false);
select public.set_staff_powers(:'pm', (select array_agg(x) from unnest(public.role_permissions('moderator')) x where x not in ('reports.messages', 'comments.remove', 'stats.view')) || '{audit.view}', 3);
select test.ok((select (x ->> 'custom')::boolean and (x ->> 'most_days')::int = 3 from json_array_elements(public.staff_team()) x where x ->> 'username' = 'fpm'), 'shown to the owner');
select set_config('request.jwt.claim.sub', :'m', false);
select test.ok((select reported_body is null and kind = 'message' from public.mod_reports() where id = :r1) and (select reported_body = 'a comment' from public.mod_reports() where id = :r2), 'the message''s words are hidden, the comment''s not');
select test.ok((select count(*) from public.reports) = 1 and not exists (select 1 from public.messages where id = :msg), 'nor any other way');
select test.expect_error(format('select public.resolve_report(%s, %L)', :r2, 'remove'), 'not_allowed');
select test.expect_error(format('select public.mod_remove_comment(%s)', :c2), 'not_allowed');
select test.expect_error('select public.admin_overview()', 'not_allowed');
select test.ok(public.has_perm('audit.view') and (select count(*) from public.audit_log) > 0, 'but the log');
select test.expect_error(format('select public.suspend_profile_owner(%L, %L, 7)', :'pp', 'x'), 'too_long_for_you');
select test.expect_error(format('select public.limit_person(%L, true, false, false, null, %L)', :'pp', 'x'), 'too_long_for_you');
select test.expect_error(format('select public.set_restrictions(%L, true, false, false, 9, %L)', :'pp', 'x'), 'too_long_for_you');
select public.limit_person(:'pp', true, false, false, 3, 'x');
select public.limit_person(:'pp', false, false, false);
select public.mod_remove_post(:post);
-- the usual ones again; older apps send no days
select set_config('request.jwt.claim.sub', :'o', false);
select public.set_staff_powers(p_profile => :'pm', p_powers => null);
select test.ok((select (x ->> 'most_days')::int = 3 from json_array_elements(public.staff_team()) x where x ->> 'username' = 'fpm'), 'days are left alone when not told');
select public.set_staff_powers(:'pm', null, 30);
select test.ok((select not (x ->> 'custom')::boolean from json_array_elements(public.staff_team()) x where x ->> 'username' = 'fpm'), 'nothing of their own any more');
-- the two new roles
select public.set_staff_role(:'pm', 'reviewer');
select set_config('request.jwt.claim.sub', :'m', false);
select test.ok(public.has_perm('appeals.handle') and public.has_perm('verification.review') and not public.has_perm('users.suspend') and not public.has_perm('reports.view'), 'a reviewer: ticks and appeals');
select set_config('request.jwt.claim.sub', :'o', false);
select public.set_staff_role(:'pm', 'appeals');
select test.ok(public.staff_rank('appeals') = 1 and public.staff_team()::text like '%"role" : "appeals"%', 'an appeal reviewer');
reset role;
rollback;
