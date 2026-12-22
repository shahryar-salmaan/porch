-- 090: collections for saved posts.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.posts(author_id, body) values (public.me(), 'Collection one') returning id as one \gset
insert into public.posts(author_id, body) values (public.me(), 'Collection two') returning id as two \gset

select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.post_bookmarks(profile_id, post_id, collection) values (public.me(), :one, 'Recipes');
insert into public.post_bookmarks(profile_id, post_id) values (public.me(), :two);
select test.ok(jsonb_array_length(public.saved_posts(p_collection := 'Recipes')) = 1, 'one post in Recipes');
select test.ok(public.saved_posts(p_collection := 'Recipes') -> 0 ->> 'collection' = 'Recipes', 'the post says its collection');
update public.post_bookmarks set collection = 'Recipes' where post_id = :two;
select test.ok((select posts from public.saved_collections() where name = 'Recipes') = 2, 'collections are counted');
select test.expect_error(format('update public.post_bookmarks set collection = %L where post_id = %s', repeat('x', 41), :two), 'collection_ok');

select set_config('request.jwt.claim.sub', :'bob', false);
update public.post_bookmarks set collection = 'Stolen' where post_id = :two;
select test.ok((select count(*) from public.saved_collections()) = 0, 'bob sees no collections of alice');
reset role;
select test.ok(not exists (select 1 from public.post_bookmarks where collection = 'Stolen'), 'bob cannot move alice''s saves');
rollback;
