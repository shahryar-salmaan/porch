-- 078: the feed applies the privacy rules itself, once per post. Its counts and posts must match
-- exactly what the rules let each person read directly.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('ff_a@test', '{"username":"ffa","display_name":"A"}'),
 ('ff_b@test', '{"username":"ffb","display_name":"B"}'),
 ('ff_c@test', '{"username":"ffc","display_name":"C"}');
select id as ua from auth.users where email='ff_a@test' \gset
select id as ub from auth.users where email='ff_b@test' \gset
select id as uc from auth.users where email='ff_c@test' \gset
select id as pa from public.profiles where username='ffa' \gset
select id as pb from public.profiles where username='ffb' \gset
select id as pc from public.profiles where username='ffc' \gset
-- A writes two posts (one public, one only for A); B and C comment, like and repost the public one
insert into public.posts (author_id, body) values (:'pa', 'Hello everyone') returning id as post \gset
insert into public.posts (author_id, body, audience) values (:'pa', 'Just for me', 'only_me') returning id as secret \gset
insert into public.posts (author_id, body) values (:'pc', 'C says hi') returning id as cpost \gset
insert into public.comments (post_id, author_id, body) values (:post, :'pb', 'nice'), (:post, :'pc', 'great'), (:post, :'pc', 'again');
insert into public.likes (post_id, user_id) values (:post, :'pb'), (:post, :'pc');
insert into public.reposts (post_id, profile_id) values (:post, :'pc');
-- C blocks B: B must not count C's comments or repost, nor see C's post
insert into public.blocks (blocker, blocked) values (:'pc', :'pb');

set local role authenticated;
-- For each person: the feed's own counts equal what the privacy rules let them read directly.
set local request.jwt.claim.sub = :'ub';
select test.ok((select comment_count = (select count(*) from public.comments where post_id = :post)
                   and like_count = (select count(*) from public.likes where post_id = :post)
                   and repost_count = (select count(*) from public.reposts where post_id = :post)
                  from public.feed_posts(p_post => :post)), 'B: counts match what B may read');
select test.ok((select comment_count = 1 and repost_count = 0 from public.feed_posts(p_post => :post)), 'B: no comments or reposts from C, who blocked B');
select test.ok(not exists (select 1 from public.feed_posts(p_author => :'pc')), 'B: C''s posts stay hidden');
select test.ok(not exists (select 1 from public.feed_posts(p_post => :secret)), 'B: an only-me post stays hidden');
select test.ok(not exists (select 1 from public.feed_posts('following', null, 50) where id in (:secret, :cpost)), 'B: none of them in a tab either');

set local request.jwt.claim.sub = :'uc';
select test.ok((select comment_count = (select count(*) from public.comments where post_id = :post)
                   and repost_count = (select count(*) from public.reposts where post_id = :post)
                  from public.feed_posts(p_post => :post)), 'C: counts match what C may read');
select test.ok((select comment_count = 2 and repost_count = 1 from public.feed_posts(p_post => :post)), 'C: B''s comment hidden from C too (a block works both ways)');

-- 079: the wrapper with photos runs with the database's rights too: still only what B may see,
-- and only B's own saved-post mark
reset role;
insert into public.post_bookmarks (post_id, profile_id) values (:post, :'pc');
set local role authenticated;
set local request.jwt.claim.sub = :'ub';
select test.ok(public.feed_posts_with_photos(p_post => :secret) = '[]'::jsonb, 'B: wrapper hides the only-me post');
select test.ok(public.feed_posts_with_photos(p_author => :'pc') = '[]'::jsonb, 'B: wrapper hides C''s posts');
select test.ok((public.feed_posts_with_photos(p_post => :post)->0->>'bookmark_id') is null, 'B: C''s saved mark is not B''s');
set local request.jwt.claim.sub = :'uc';
select test.ok((public.feed_posts_with_photos(p_post => :post)->0->>'bookmark_id') is not null, 'C: sees their own saved mark');

set local request.jwt.claim.sub = :'ua';
select test.ok((select comment_count = 3 and like_count = 2 and repost_count = 1 from public.feed_posts(p_post => :post)), 'A sees everything on their own post');
select test.ok(exists (select 1 from public.feed_posts(p_post => :secret)), 'A sees their own only-me post');
reset role;
select test.ok((select prosecdef from pg_proc where oid = 'public.feed_posts(text,timestamptz,int,uuid,uuid,bigint,int)'::regprocedure)
  and not has_function_privilege('anon', 'public.feed_posts(text,timestamptz,int,uuid,uuid,bigint,int)', 'execute'), 'feed runs with its own rules; not for signed-out visitors');
select test.ok((select prosecdef from pg_proc where oid = 'public.feed_posts_with_photos(text,timestamptz,int,uuid,uuid,bigint,int)'::regprocedure)
  and not has_function_privilege('anon', 'public.feed_posts_with_photos(text,timestamptz,int,uuid,uuid,bigint,int)', 'execute'), 'wrapper too; not for signed-out visitors');
rollback;
