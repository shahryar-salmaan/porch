-- 095: the owner corrects public things; nobody else can, and the person is told.
begin;
select id as alice from auth.users where email = 'alice@test' \gset
select id as bob from auth.users where email = 'bob@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
delete from public.friendships where :'p_bob' in (requester, addressee) and :'p_alice' in (requester, addressee);
delete from public.blocks where :'p_bob' in (blocker, blocked);
delete from public.staff_roles where role = 'owner' or owner_id in (:'alice', :'bob');
insert into public.staff_roles (owner_id, role) values (:'alice', 'admin');
insert into public.posts (author_id, body, audience) values (:'p_bob', 'a bad word', 'public') returning id as pub \gset
insert into public.posts (author_id, body, audience) values (:'p_bob', 'for me', 'only_me') returning id as priv \gset
insert into public.comments (post_id, author_id, body) values (:pub, :'p_bob', 'rude') returning id as com \gset
insert into public.communities (slug, name, created_by) values ('owner-edit-test', 'Bad name', :'p_bob') returning id as grp \gset
insert into public.community_members (community_id, profile_id, role) values (:'grp', :'p_bob', 'admin') on conflict do nothing;

set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
-- an admin is not enough
select test.expect_error(format('select public.owner_edit_post(%s, %L, %L)', :pub, 'x', 'because'), 'not_allowed');
select test.expect_error(format('select public.owner_edit_comment(%s, %L, %L)', :com, 'x', 'because'), 'not_allowed');
select test.expect_error(format('select public.owner_edit_profile(%L, %L, %L)', :'p_bob', 'because', 'x'), 'not_allowed');
select test.expect_error(format('select public.owner_edit_group(%L, %L, %L)', :'grp', 'because', 'x'), 'not_allowed');
reset role;
update public.staff_roles set role = 'owner' where owner_id = :'alice';
set role authenticated;
select test.expect_error(format('select public.owner_edit_post(%s, %L, %L)', :pub, 'x', ' '), 'reason_needed');
-- a post kept private stays out of reach
select test.expect_error(format('select public.owner_edit_post(%s, %L, %L)', :priv, 'x', 'because'), 'not_allowed');
select public.owner_edit_post(:pub, 'a kind word', 'Rude language');
select test.ok((select body from public.posts where id = :pub) = 'a kind word', 'the owner can edit a post');
select test.ok((select by_porch and body = 'a bad word' from public.post_edits where post_id = :pub order by id desc limit 1), 'the old text is kept, marked as changed by Porch');
select public.owner_edit_comment(:com, 'polite', 'Rude language');
select public.owner_edit_profile(:'p_bob', 'Fake name', 'Bobby', null, 'Hello', true);
select test.expect_error(format('select public.owner_edit_profile(%L, %L, null, %L)', :'p_bob', 'because', 'alice'), 'username_taken');
select public.owner_edit_group(:'grp', 'Bad name', 'Good name');
reset role;
select test.ok((select body from public.comments where id = :com) = 'polite', 'the owner can edit a comment');
select test.ok((select display_name = 'Bobby' and bio = 'Hello' and username = 'bob' and avatar_url is null from public.profiles where id = :'p_bob'), 'the owner can edit a profile, only what was given');
select test.ok((select name from public.communities where id = :'grp') = 'Good name', 'the owner can edit a group');
select test.ok((select count(*) from public.notices where profile_id = :'p_bob' and title like 'Porch edited your%') = 4, 'the person is told each time');
select test.ok((select count(*) from public.audit_log where action in ('content.post_edited', 'content.comment_edited', 'profile.edited', 'group.edited') and actor_id = :'alice') = 4, 'every edit is logged');
rollback;
