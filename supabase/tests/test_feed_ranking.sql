-- Run after test_core.sql (test.ok). Freeze now() across all score comparisons.
\set ON_ERROR_STOP on
\echo 'For You: accepted follows, self-reposts and deliberate unfollows (#5, #58)'
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('writer@test', '{"username":"feedwriter","display_name":"Writer"}'),
 ('reader@test', '{"username":"feedreader","display_name":"Reader"}'),
 ('scout@test',  '{"username":"feedscout","display_name":"Scout"}'),
 ('fan@test',    '{"username":"feedfan","display_name":"Fan"}');
select id as writer from auth.users where email='writer@test' \gset
select id as reader from auth.users where email='reader@test' \gset
select id as scout from auth.users where email='scout@test' \gset
select id as fan from auth.users where email='fan@test' \gset
select id as author from public.profiles where username='feedwriter' \gset

-- Older than the new-post sampling window, so no random discovery.
insert into public.posts(author_id,body,created_at)
values (:'author','Test ranking',now()-interval '3 days') returning id as post \gset
set local role authenticated;
set local request.jwt.claim.sub = :'reader';
select test.ok(not exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'unfollowed stranger needs engagement for discovery');
insert into public.follows(follower,followee) values(public.me(),:'author');
select score as initial from public.feed_posts('for_you',null,50) where id=:post \gset
select test.ok(:initial > 0 and not public.are_friends(public.me(),:'author'),
  'following alone qualifies an otherwise undiscoverable post');

set local request.jwt.claim.sub = :'writer';
insert into public.reposts(post_id,profile_id) values(:post,public.me());
set local request.jwt.claim.sub = :'reader';
select test.ok((select score = :initial::double precision and repost_count = 1
  from public.feed_posts('for_you',null,50) where id=:post),
  'self-repost counts for display without boosting rank');

set local request.jwt.claim.sub = :'fan';
insert into public.likes(post_id,user_id) values(:post,public.me());
set local request.jwt.claim.sub = :'scout';
select test.ok(not exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'one like and a self-repost do not meet the discovery threshold');
set local request.jwt.claim.sub = :'reader';
select score as liked from public.feed_posts('for_you',null,50) where id=:post \gset
set local request.jwt.claim.sub = :'fan';
insert into public.reposts(post_id,profile_id) values(:post,public.me());
set local request.jwt.claim.sub = :'scout';
select test.ok(exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'one like and another profile’s repost qualify for discovery');
set local request.jwt.claim.sub = :'reader';
select test.ok((select score > :liked::double precision and repost_count = 2
  from public.feed_posts('for_you',null,50) where id=:post),
  'another profile’s repost increases the score');
delete from public.follows where follower=public.me() and followee=:'author';
select test.ok(not exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'deliberate unfollow wins even when the post qualifies for discovery');
insert into public.follows(follower,followee) values(public.me(),:'author');
select test.ok(exists(select from public.feed_posts('for_you',null,50) where id=:post),
  'following again clears the exclusion');

-- Same score inputs, same author. The higher id wins the raw-score tie and the
-- other post is downweighted once more by the author spread.
reset role;
insert into public.posts(author_id,body,created_at)
values (:'author','Score reuse A',now()-interval '4 days') returning id as score_a \gset
insert into public.posts(author_id,body,created_at)
values (:'author','Score reuse B',now()-interval '4 days') returning id as score_b \gset

select id as scout_profile from public.profiles where username='feedscout' \gset
select id as fan_profile from public.profiles where username='feedfan' \gset
select id as private_author from public.profiles where username='feedreader' \gset
insert into public.follows(follower,followee,status)
values (:'scout_profile',:'fan_profile','accepted'), (:'fan_profile',:'scout_profile','accepted'),
       (:'scout_profile',:'author','accepted');
insert into public.posts(author_id,body,audience,boost) values
  (:'fan_profile','Mutual-friends audience','friends',2),
  (:'fan_profile','Only me audience','only_me',2),
  (:'fan_profile','Custom audience allowed','custom',2),
  (:'fan_profile','Custom audience denied','custom',2);
insert into public.post_audience(post_id,profile_id)
select id, :'scout_profile' from public.posts where body='Custom audience allowed';

insert into public.posts(author_id,body,boost) values(:'private_author','Private profile feed post',2);
update public.profiles set is_private=true where id=:'private_author';
insert into public.communities(slug,name,privacy) values
  ('feed-open-group','Feed open group','public'),
  ('feed-closed-group','Feed closed group','private');
insert into public.posts(author_id,body,community_id,boost)
select :'private_author', name, id, 2 from public.communities where slug in ('feed-open-group','feed-closed-group');

set local role authenticated;
set local request.jwt.claim.sub = :'scout';
with ranked as (select id,score from public.feed_posts('for_you',null,50))
select test.ok(abs(a.score - b.score * 0.55) < 1e-9 and b.score > a.score,
  'materialized scores preserve author spread and the id tie-break')
from ranked a join ranked b on b.id=:score_b where a.id=:score_a;
select test.ok((select count(*)=2 from public.feed_posts('for_you',null,50) where id in (:score_a,:score_b)),
  'both posts used in the author-spread check are returned');
select test.ok(exists (select from public.feed_posts('following',null,50) where id=:post)
  and not exists (select from public.feed_posts('friends',null,50) where id=:post),
  'one-way follows appear in Following but not Friends');
select test.ok(exists (select from public.feed_posts('friends',null,50) where body='Mutual-friends audience'),
  'mutual follows still qualify friends-audience posts for Friends');
select test.ok((select count(*)=3 from public.feed_posts('for_you',null,50)
  where body in ('Mutual-friends audience','Custom audience allowed','Feed open group')),
  'ranked feed includes eligible friends, selected custom audiences and public-group posts by private authors');
select test.ok(not exists (select from public.feed_posts('for_you',null,50)
  where body in ('Only me audience','Custom audience denied','Private profile feed post','Feed closed group')),
  'ranked feed excludes audiences, private profiles and groups that the viewer cannot see');

-- The shared RPC also serves direct post, group and profile pages.
reset role;
select id as allowed_post from public.posts where body='Custom audience allowed' \gset
select id as private_post from public.posts where body='Private profile feed post' \gset
select id as open_group from public.communities where slug='feed-open-group' \gset
select id as closed_group from public.communities where slug='feed-closed-group' \gset
set local role authenticated;
select test.ok(exists (select from public.feed_posts(p_post => :allowed_post))
  and not exists (select from public.feed_posts(p_post => :private_post))
  and exists (select from public.feed_posts(p_community => :'open_group'))
  and not exists (select from public.feed_posts(p_community => :'closed_group'))
  and not exists (select from public.feed_posts(p_author => :'private_author')),
  'direct feed RPC paths preserve post, group and profile visibility');

-- Feed pages use the real cursor and preserve order within a fixed snapshot.
with all_rows as (
  select array_agg(id order by ordinality) as ids from public.feed_posts('for_you',null,4) with ordinality
), page_one as (
  select array_agg(id order by ordinality) as ids from public.feed_posts('for_you',null,2) with ordinality
), page_two as (
  select array_agg(id order by ordinality) as ids
  from public.feed_posts('for_you',null,2,null,null,null,2) with ordinality
)
select test.ok(cardinality(all_rows.ids)=4 and not (page_one.ids && page_two.ids)
  and all_rows.ids=page_one.ids || page_two.ids,
  'ranked offset pages match the ordered result without duplicates')
from all_rows, page_one, page_two;

-- The only posts at these timestamps come from the two followed test authors.
reset role;
insert into public.posts(author_id,body,created_at) values
  (:'fan_profile','Cursor newest mutual',now() - interval '51 days'),
  (:'author','Cursor one-way',now() - interval '52 days'),
  (:'fan_profile','Cursor older mutual',now() - interval '53 days');
set local role authenticated;
with tabs(tab, next_body) as (
  values ('following','Cursor one-way'), ('friends','Cursor older mutual')
), first_page as (
  select tabs.*, p.id, p.body, p.created_at
  from tabs cross join lateral public.feed_posts(tabs.tab,now()-interval '50 days',1) p
), second_page as (
  select f.*, p.id as next_id, p.body as actual_next_body
  from first_page f cross join lateral public.feed_posts(f.tab,f.created_at,1) p
)
select test.ok(count(*)=2 and bool_and(body='Cursor newest mutual' and actual_next_body=next_body and id<>next_id),
  'chronological timestamp cursors page in descending order with each tab’s membership rules')
from second_page;

insert into public.blocks(blocker,blocked) values(public.me(), :'fan_profile');
select test.ok(not exists (select from public.feed_posts('for_you',null,50) where author_id=:'fan_profile'),
  'ranking never exposes posts from a blocked author');
rollback;
