-- 147: the owner deletes a resolved report for good.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.staff_roles;
insert into public.staff_roles (owner_id, role) values (:'alice', 'owner'), (:'bob', 'admin');
delete from public.files_to_delete;
\set pic 'https://x.supabase.co/storage/v1/object/public/photos/'
insert into public.posts (author_id, body, image_url) values (:'p_carol', 'Bad words', :'pic' || :'p_carol' || '/bad.jpg') returning id as post \gset
insert into public.posts (author_id, body, image_url) values (:'p_carol', 'Fine', :'pic' || :'p_carol' || '/fine.jpg') returning id as fine \gset
insert into public.reports (reporter, post_id, category) values (:'p_bob', :post, 'hate') returning id as r1 \gset
insert into public.reports (reporter, post_id, category) values (:'p_bob', :fine, 'spam') returning id as r2 \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format('select public.delete_report(%s)', :r1), 'not_resolved');
select public.resolve_report(:r1, 'remove', '');
select public.resolve_report(:r2, 'dismiss', '');
select set_config('request.jwt.claim.sub', :'bob', false);
select test.expect_error(format('select public.delete_report(%s)', :r1), 'not_allowed');
select set_config('request.jwt.claim.sub', :'alice', false);
select public.delete_report(:r1);
select public.delete_report(:r1);   -- twice is no error
select public.delete_report(:r2);
select test.ok(not exists (select from public.mod_reports(false, 100) where id in (:r1, :r2)), 'both are gone from Resolved');
reset role;
select test.ok((select count(*) = 1 and bool_and(names = array[:'p_carol' || '/bad.jpg']) from public.files_to_delete), 'the removed post''s picture goes, the other stays');
select test.ok(exists (select from public.posts where id = :fine), 'a dismissed post stays');
select test.ok((select count(*) = 2 and not bool_or(details::text like '%Bad words%') from public.audit_log where action = 'report.deleted'), 'the log says it was deleted, not what it said');
rollback;
