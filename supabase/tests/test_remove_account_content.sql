-- 054: staff remove everything a spam account posted, in one step.
begin;
insert into auth.users (email, raw_user_meta_data) values ('spam054@test', '{"username":"spam054","display_name":"Spam"}');
select id as spam from auth.users where email = 'spam054@test' \gset
select id as owner from auth.users where email = 'owner@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_spam from public.profiles where username = 'spam054' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'spam', false);
insert into public.posts (author_id, body) values (public.me(), 'Buy now 1'), (public.me(), 'Buy now 2');
insert into public.comments (post_id, author_id, body)
  select id, public.me(), 'cheap pills' from public.posts where body = 'Buy now 1';
insert into public.follows (follower, followee) values (public.me(), :'p_alice');
select public.create_group('Spam room', array[:'p_alice'::uuid]) as room \gset
insert into public.messages (chat_id, sender_id, body) values (:'room', public.me(), 'click my link');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format('select public.admin_remove_account_content(%L)', :'p_spam'), 'not_allowed');

select set_config('request.jwt.claim.sub', :'owner', false);
select public.admin_remove_account_content(:'p_spam', 'spam attack') as result \gset
select test.ok((:'result'::jsonb ->> 'posts')::int = 2 and (:'result'::jsonb ->> 'comments')::int = 1
  and (:'result'::jsonb ->> 'messages')::int = 1 and (:'result'::jsonb ->> 'follows')::int = 1, 'counts what was removed');
reset role;
select test.ok(not exists (select 1 from public.posts where author_id = :'p_spam'), 'posts are gone');
select test.ok(not exists (select 1 from public.messages where sender_id = :'p_spam' and deleted_at is null and kind <> 'system'),
  'messages are hidden for everyone');
select test.ok(exists (select 1 from public.audit_log where action = 'user.content_removed' and details ->> 'reason' = 'spam attack'),
  'the clean-up is in the audit log');
set role authenticated;
select test.expect_error(format('select public.admin_remove_account_content(%L)',
  (select profile_id from public.profile_owners where owner_id = :'owner' and is_main)), 'not_allowed');
reset role;
rollback;
