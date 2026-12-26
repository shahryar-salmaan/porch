-- 127: the ID badge, its private pictures, and the recheck.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select owner_id as alice from public.profile_owners where profile_id = :'p_alice' \gset
select po.owner_id as bob, p.id as p_bob from public.profile_owners po join public.profiles p on p.id = po.profile_id
 where p.username <> 'alice' and not p.is_bot and not p.is_page and po.is_main and po.owner_id not in (:'alice', :'owner', :'adam')
   and not exists (select 1 from public.banned_accounts b where b.owner_id = po.owner_id) limit 1 \gset
delete from public.verification_requests; update public.profiles set verified = null;
delete from public.account_settings where owner_id in (:'alice', :'bob');
\set f1 '11111111-1111-4111-8111-111111111111.jpg'
\set f2 '22222222-2222-4222-8222-222222222222.jpg'
select jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text as fresh \gset
set role authenticated;
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', :'alice', false);

-- asking: the blue one needs a link, the ID badge a picture, the old kind is gone
select test.expect_error($$select public.request_verification('creator', 'I make films about tea')$$, 'link_required');
select test.expect_error($$select public.request_verification('person', 'it is really me here')$$, 'use_id_badge');
select test.expect_error($$select public.request_verification('identity', '')$$, 'id_needed');
select test.expect_error(format($$select public.request_verification('identity', '', '', array[%L])$$, :'p_alice' || '/' || :'f1'), 'id_needed');
select test.expect_error(format($$insert into public.verification_requests (profile_id, kind, note) values (%L, 'identity', 'x')$$, :'p_alice'), 'permission denied');
-- pictures go only into your own folder
select test.expect_error(format($$insert into storage.objects (bucket_id, name) values ('verification-ids', %L)$$, :'p_bob' || '/' || :'f1'), 'row-level security');
select test.expect_error(format($$insert into storage.objects (bucket_id, name) values ('verification-ids', %L)$$, :'p_alice' || '/photo.jpg'), 'row-level security');
insert into storage.objects (bucket_id, name) values ('verification-ids', :'p_alice' || '/' || :'f1'), ('verification-ids', :'p_alice' || '/' || :'f2');
select test.expect_error(format($$select public.request_verification('identity', '', '', array[%L, %L])$$, :'p_alice' || '/' || :'f1', :'p_alice' || '/' || :'f1'), 'id_needed');
select public.request_verification('identity', '', '', array[:'p_alice' || '/' || :'f1']) as req \gset
select test.expect_error($$select public.request_verification('creator', 'I make films about tea', 'https://example.com/me')$$, 'pending');
select test.expect_error(format($$insert into storage.objects (bucket_id, name) values ('verification-ids', %L)$$, :'p_alice' || '/33333333-3333-4333-8333-333333333333.jpg'), 'row-level security');
-- nobody else sees them: not another person, not an admin, not the owner before opening
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select count(*) from storage.objects where bucket_id = 'verification-ids') = 0, 'other people see no IDs');
select test.expect_error($$select public.open_verification_id(1)$$, 'not_allowed');
select test.expect_error($$select * from public.verified_list()$$, 'not_allowed');
select test.expect_error(format($$select public.recheck_verified(%L, true)$$, :'p_alice'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'adam', false), set_config('request.jwt.claims', :'fresh', false);
select test.ok((select count(*) from storage.objects where bucket_id = 'verification-ids') = 0, 'admins see no IDs');
select test.ok((select kind from public.verification_queue() where id = :req) = 'identity', 'an admin sees that there is one');
select test.expect_error(format($$select public.open_verification_id(%s)$$, :req), 'not_allowed');
select test.expect_error($$select public.verification_id_leftovers()$$, 'not_allowed');
select test.expect_error(format($$select public.review_verification(%s, true)$$, :req), 'owner_only');
select test.expect_error(format($$select public.set_verified(%L, 'identity')$$, :'p_alice'), 'owner_only');
select set_config('request.jwt.claim.sub', :'owner', false), set_config('request.jwt.claims', '{}', false);
select test.ok((select count(*) from storage.objects where bucket_id = 'verification-ids') = 0, 'nor the owner, before opening');
select test.expect_error(format($$select public.open_verification_id(%s)$$, :req), 'recent_verification_required');
select set_config('request.jwt.claims', :'fresh', false);
select test.expect_error(format($$select public.review_verification(%s, true)$$, :req), 'id_not_opened');
select test.ok(public.open_verification_id(:req) = array[:'p_alice' || '/' || :'f1'], 'the owner opens it with a code');
select test.ok((select count(*) from storage.objects where bucket_id = 'verification-ids') = 1, 'and sees that one only');
select test.expect_error(format($$select public.review_verification(%s, true)$$, :req), 'id_not_deleted');
delete from storage.objects where bucket_id = 'verification-ids';
select public.review_verification(:req, true);
select test.ok((select verified from public.profiles where id = :'p_alice') = 'identity', 'the ID badge is given');
reset role;
select test.ok((select id_files = '{}' from public.verification_requests where id = :req), 'nothing about the pictures is kept');
select test.ok((select count(*) from storage.objects where bucket_id = 'verification-ids') = 1, 'the picture they never sent is still there');
select test.ok((select count(*) from public.audit_log where action = 'verification.id_opened' and target_profile = :'p_alice') = 1, 'opening it is logged');
update storage.objects set created_at = now() - interval '2 hours' where bucket_id = 'verification-ids';
set role authenticated;
select test.ok(cardinality(public.verification_id_leftovers()) = 1, 'leftovers are found');
delete from storage.objects where bucket_id = 'verification-ids';
reset role; select test.ok((select count(*) from storage.objects where bucket_id = 'verification-ids') = 0, 'and deleted'); set role authenticated;

-- with the ID badge you can still ask for the blue one, and take the request back
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error($$select public.request_verification('identity', '')$$, 'already_verified');
select public.request_verification('creator', 'I make films about tea', 'https://example.com/me');
select public.cancel_verification();
select test.ok((select count(*) from public.verification_requests where status = 'pending') = 0, 'taken back');
insert into storage.objects (bucket_id, name) select 'verification-ids', :'p_alice' || '/' || :'f1';
delete from storage.objects where bucket_id = 'verification-ids';   -- your own, any time

-- the recheck
select set_config('request.jwt.claim.sub', :'adam', false);
select public.set_verified(:'p_bob', 'creator');
select test.ok((select checked_at is not null from public.verified_list() where id = :'p_bob'), 'just given is just checked');
reset role;
delete from public.verification_checks where profile_id = :'p_bob';
-- more badges (129): asked for with a link; the government one is only the owner's to give
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error($$select public.request_verification('government', 'The tax office in Dhaka')$$, 'link_required');
select test.expect_error($$select public.request_verification('official', 'I am the boss here', 'https://example.com')$$, 'bad');
select public.request_verification('government', 'The tax office in Dhaka', 'https://example.gov.bd') as gov \gset
select set_config('request.jwt.claim.sub', :'adam', false);
select test.expect_error(format($$select public.review_verification(%s, true)$$, :gov), 'owner_only');
select test.expect_error(format($$select public.set_verified(%L, 'government')$$, :'p_bob'), 'owner_only');
select public.set_verified(:'p_bob', k) from unnest(array['figure','media','organization','creator']) k;
select set_config('request.jwt.claim.sub', :'owner', false);
select public.review_verification(:gov, true);
reset role;
select test.ok((select verified from public.profiles where id = :'p_alice') = 'government', 'the owner approves it');
select test.ok((select count(*) from public.notifications where user_id = :'p_alice' and kind = 'verified') >= 1, 'and they are told');
select test.ok((select bool_and(actor_id = user_id) from public.notifications where kind in ('verified', 'verify_declined')), 'without learning who in the team decided');
select test.ok(not has_function_privilege('authenticated', 'public.notify_from_porch(uuid, text)', 'execute'), 'nobody can send such a notification');
update public.profiles set verified = 'identity' where id = :'p_alice';
delete from public.verification_checks where profile_id = :'p_bob';
select set_config('request.jwt.claim.sub', :'adam', false);
update public.profiles set display_name = 'Someone Famous' where id = :'p_alice';
set role authenticated;
select test.ok((select checked_at is null and old_name is not null from public.verified_list() where id = :'p_alice'), 'a new name must be checked again');
select test.ok((select checked_at is null and old_name is null from public.verified_list() where id = :'p_bob'), 'not looked at yet');
select public.recheck_verified(:'p_alice', true);
select test.ok((select checked_at is not null from public.verified_list() where id = :'p_alice'), 'kept');
select public.recheck_verified(:'p_bob', false, 'No link to your work');
select public.recheck_verified(:'p_bob', false, 'twice does nothing more');
reset role;
select test.ok((select verified is null from public.profiles where id = :'p_bob'), 'the badge is gone');
select test.ok((select count(*) from public.notices where profile_id = :'p_bob' and title = 'Your verified badge was removed' and body like '%No link to your work%') = 1, 'and they are told once');
select set_config('request.jwt.claims', '{}', false), set_config('request.jwt.claim.sub', '', false);
rollback;
