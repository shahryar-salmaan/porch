\set ON_ERROR_STOP on
\echo 'Saved Posts: active profile, visibility, removal, and cascade'
begin;

insert into auth.users (email, raw_user_meta_data) values
 ('saved-author@test', '{"username":"savedauthor","display_name":"Saved Author"}'),
 ('saved-reader@test', '{"username":"savedreader","display_name":"Saved Reader"}'),
 ('saved-other@test', '{"username":"savedother","display_name":"Saved Other"}');
select id as author_user from auth.users where email = 'saved-author@test' \gset
select id as reader_user from auth.users where email = 'saved-reader@test' \gset
select id as other_user from auth.users where email = 'saved-other@test' \gset
select id as author from public.profiles where username = 'savedauthor' \gset
select id as reader from public.profiles where username = 'savedreader' \gset

insert into public.posts(author_id, body) values (:'author', 'Public reading list post') returning id as post \gset
insert into public.posts(author_id, body, audience) values (:'author', 'Not visible', 'only_me') returning id as hidden \gset

create function pg_temp.save_denied(requested_profile uuid, requested_post bigint)
returns boolean language plpgsql security invoker as $$
begin
  insert into public.saved_posts(profile_id, post_id) values (requested_profile, requested_post);
  return false;
exception when insufficient_privilege then return true;
end;
$$;

set local role authenticated;
set local request.jwt.claim.sub = :'reader_user';
insert into public.saved_posts(profile_id, post_id) values (:'reader', :post);
insert into public.saved_posts(profile_id, post_id) values (:'reader', :post) on conflict (profile_id, post_id) do nothing;
select test.ok((select count(*) = 1 from public.saved_posts), 'saving a visible post is idempotent');
select test.ok(pg_temp.save_denied(:'reader', :hidden), 'cannot save a hidden post');
select test.ok(pg_temp.save_denied(:'author', :post), 'cannot save into another account');

select public.create_profile('savedalternate', 'Saved Alternate') as alternate \gset
select public.set_active_profile(:'alternate');
select test.ok(not exists (select from public.saved_posts), 'switching to a linked profile hides the main profile list');
select test.ok(pg_temp.save_denied(:'reader', :post), 'a linked account cannot save as an inactive profile');
insert into public.saved_posts(profile_id, post_id) values (:'alternate', :post);
delete from public.saved_posts where profile_id = :'alternate' and post_id = :post;
select test.ok(not exists (select from public.saved_posts), 'remove only affects the active profile');
select public.set_active_profile(:'reader');
select test.ok(exists (select from public.saved_posts where post_id = :post), 'switching back restores the main profile list');

set local request.jwt.claim.sub = :'other_user';
select test.ok(not exists (select from public.saved_posts), 'another account cannot read bookmarks');

reset role;
insert into public.blocks(blocker, blocked) values (:'author', :'reader');
set local role authenticated;
set local request.jwt.claim.sub = :'reader_user';
select test.ok(not exists (select from public.saved_posts where post_id = :post), 'a block hides a previously saved post');

reset role;
delete from public.blocks where blocker = :'author' and blocked = :'reader';
update public.posts set audience = 'only_me' where id = :post;
set local role authenticated;
set local request.jwt.claim.sub = :'reader_user';
select test.ok(not exists (select from public.saved_posts where post_id = :post), 'a saved post disappears when no longer visible');

reset role;
delete from public.posts where id = :post;
select test.ok(not exists (select from public.saved_posts where post_id = :post), 'deleted posts remove their bookmarks');
rollback;
