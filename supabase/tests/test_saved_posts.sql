begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as alice_page from public.profiles where username = 'alicebakes' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.posts(author_id, body) values (public.me(), 'Bookmark fixture one') returning id as first_post \gset
insert into public.posts(author_id, body) values (public.me(), 'Bookmark fixture two') returning id as second_post \gset
insert into public.posts(author_id, body, audience) values (public.me(), 'Bookmark fixture private', 'only_me')
returning id as private_post \gset

select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.post_bookmarks(profile_id, post_id) values (public.me(), :first_post) returning id as first_save \gset
insert into public.post_bookmarks(profile_id, post_id) values (public.me(), :second_post) returning id as second_save \gset
select test.ok((public.saved_posts(p_limit := 1) -> 0 ->> 'id')::bigint = :second_post, 'newest bookmark appears first');
select test.ok((public.saved_posts(p_before := :second_save) -> 0 ->> 'id')::bigint = :first_post,
  'bookmark cursor gives next page');
select test.ok((public.feed_posts_with_photos(p_post := :first_post) -> 0 ->> 'bookmark_id')::bigint = :first_save,
  'feed shows the current profile bookmark');
select test.expect_error(format('insert into public.post_bookmarks(profile_id,post_id) values (public.me(),%s)', :first_post),
  'duplicate key');
select test.expect_error(format('insert into public.post_bookmarks(profile_id,post_id) values (public.me(),%s)', :private_post),
  'row-level security');
select test.expect_error(format('insert into public.post_bookmarks(profile_id,post_id) values (%L,%s)', :'p_bob', :second_post),
  'row-level security');

select public.set_active_profile(:'alice_page');
select test.ok(public.saved_posts() = '[]'::jsonb and not exists(select from public.post_bookmarks),
  'switching to a page hides bookmarks from the main profile');
select public.set_active_profile(:'p_alice');

select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not exists(select from public.post_bookmarks), 'the author cannot read who saved their posts');
select test.ok(public.feed_posts_with_photos(p_post := :first_post) -> 0 ->> 'bookmark_id' is null,
  'the author cannot see someone else’s bookmark in the feed');
select public.set_post_options(p_post := :first_post, p_audience := 'only_me');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(jsonb_array_length(public.saved_posts()) = 1, 'saved list respects visibility changes');
delete from public.post_bookmarks where id = :first_save;
delete from public.post_bookmarks where id = :second_save;
select test.ok(not exists(select from public.post_bookmarks), 'you can remove visible and unavailable bookmarks');
select test.ok(public.saved_posts() = '[]'::jsonb, 'removal clears the saved list');
rollback;
