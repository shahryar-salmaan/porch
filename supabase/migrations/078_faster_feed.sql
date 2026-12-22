-- 078: the home feed, about 4 times faster.
--
-- The live database showed a feed load taking about 0.8 s for only ~140 posts. The feed asked
-- "may this person see this post?" again for every like, comment and repost it counted (each
-- answer itself a chain of lookups). Now the feed runs with the database's own rights and applies
-- the same privacy rules itself, once per post:
--   - posts: can_see_post (or your own profiles' posts), as before;
--   - authors and tagged people: not someone who blocked you (unless it's you or you're an admin);
--   - comment and repost counts: none from people in a block with you (same exceptions).
-- Who can see what does not change. Safe to run more than once.

CREATE OR REPLACE FUNCTION public.feed_posts(p_tab text DEFAULT 'for_you'::text, p_before timestamp with time zone DEFAULT NULL::timestamp with time zone, p_limit integer DEFAULT 20, p_author uuid DEFAULT NULL::uuid, p_community uuid DEFAULT NULL::uuid, p_post bigint DEFAULT NULL::bigint, p_offset integer DEFAULT 0)
 RETURNS TABLE(id bigint, body text, audience text, image_url text, created_at timestamp with time zone, community_id uuid, author_id uuid, author_username text, author_name text, author_avatar text, author_verified text, author_is_bot boolean, author_is_page boolean, like_count bigint, comment_count bigint, repost_count bigint, liked_by_me boolean, reposted_by_me boolean, score double precision, my_reaction text, top_reactions text[], hidden_from_profile boolean, feeling text, location text, quote_of bigint, boost real, tagged jsonb, edited_at timestamp with time zone)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  with me as (select public.me() as id),
  -- (078) What the privacy rules used to work out once per row, worked out once:
  -- the profiles and pages you own, whether you're an admin, and blocks involving you.
  mine as materialized (select public.my_profile_ids() as id),
  staff as materialized (select public.is_admin() as admin),
  blocks_me as materialized (select b.blocker as id from public.blocks b where b.blocked = (select id from me)),
  in_block as materialized (
    select case when b.blocker = (select id from me) then b.blocked else b.blocker end as id
      from public.blocks b where b.blocker = (select id from me) or b.blocked = (select id from me)),
  ranked_tab as (
    select (p_tab is null or p_tab not in ('friends', 'following'))
           and p_post is null and p_author is null and p_community is null as yes
  ),
  visible_posts as not materialized (
    select po.* from public.posts po
     -- Make the ranked date bound usable before per-row visibility work.
     where po.created_at >= (select case when yes then now() - interval '30 days' else '-infinity'::timestamptz end from ranked_tab)
       and (p_before is null or po.created_at < p_before)
       -- the posts rules: one check per post (078)
       and (public.can_see_post(po.id) or po.author_id in (select id from mine))
       and case
             when p_post is not null then po.id = p_post
             when p_community is not null then po.community_id = p_community
             -- a profile shows its own posts (unless hidden there) and posts it was tagged in
             when p_author is not null then po.community_id is null and (
                    (po.author_id = p_author and (not po.hidden_from_profile or po.author_id = (select id from me)))
                 or exists (select 1 from public.post_tags t where t.post_id = po.id and t.profile_id = p_author and t.status = 'accepted'))
             when p_tab = 'friends' then po.community_id is null
                  and (po.author_id = (select id from me)
                       or (public.are_friends((select id from me), po.author_id)
                           and exists (select 1 from public.follows f where f.follower = (select id from me)
                                         and f.followee = po.author_id and f.status = 'accepted')))
             when p_tab = 'following' then po.community_id is null
                  and (po.author_id = (select id from me)
                       or exists (select 1 from public.follows f where f.follower = (select id from me)
                                    and f.followee = po.author_id and f.status = 'accepted'))
             -- For you: the last 30 days, public groups included, not staff-hidden posts
             else not exists(select from public.feed_unfollows u where u.viewer=(select id from me) and u.author=po.author_id)
                  and po.created_at > now() - interval '30 days' and po.boost > 0
                  and (po.community_id is null or (select privacy from public.communities c where c.id = po.community_id) = 'public')
           end
  ),
  candidates as not materialized (
    select po.*, a.username, a.display_name, a.avatar_url, a.verified, a.is_bot, a.is_page, a.reach
    from visible_posts po join public.profiles a on a.id = po.author_id
    where (select yes from ranked_tab) and a.reach > 0
      -- the profiles rule: not someone who blocked you (078)
      and (a.id in (select id from mine) or (select admin from staff) or a.id not in (select id from blocks_me))

    union all

    -- Select the chronological page before counting engagement. The lateral
    -- lookup keeps the author visibility check in the ordered scan.
    (select po.*, a.username, a.display_name, a.avatar_url, a.verified, a.is_bot, a.is_page, a.reach
     from visible_posts po join lateral (
       select a.username, a.display_name, a.avatar_url, a.verified, a.is_bot, a.is_page, a.reach
       from public.profiles a where a.id = po.author_id
         and (a.id in (select id from mine) or (select admin from staff) or a.id not in (select id from blocks_me))
       offset 0
     ) a on true
     where not (select yes from ranked_tab)
     order by po.created_at desc, po.id desc
     offset greatest(coalesce(p_offset, 0), 0)
     limit least(greatest(coalesce(p_limit, 20), 1), 50))
  ),
  base as (
    select po.*,
           (select count(*) from public.likes l where l.post_id = po.id) as likes,
           -- the comments and reposts rules: none from people in a block with you (078)
           (select count(*) from public.comments c where c.post_id = po.id
              and (c.author_id in (select id from mine) or (select admin from staff) or c.author_id not in (select id from in_block))) as comments,
           (select count(*) from public.reposts r where r.post_id = po.id
              and (r.profile_id in (select id from mine) or (select admin from staff) or r.profile_id not in (select id from in_block))) as reposts
    from candidates po
  ),
  -- For You only: recent interactions with each author.
  interactions as (
    select author_id, sum(weight)::int affinity from (
      select p.author_id, 1 weight from public.likes l join public.posts p on p.id=l.post_id
        where (select yes from ranked_tab) and l.user_id=(select id from me) and l.created_at > now()-interval '60 days'
          and public.can_see_post(p.id)   -- only posts you can still see, as the likes and comments rules required (078)
      union all
      select p.author_id, 2 from public.comments c join public.posts p on p.id=c.post_id
        where (select yes from ranked_tab) and c.author_id=(select id from me) and c.created_at > now()-interval '60 days'
          and public.can_see_post(p.id)
    ) activity group by author_id
  ),
  -- Eligibility and ranking both use these lookups. Evaluate them once per candidate.
  facts as materialized (
    select b.*,
           case when not (select yes from ranked_tab) then 'other'
                when b.author_id = (select id from me) then 'me'
                when public.are_friends((select id from me), b.author_id) then
                  case when exists(select from public.follows f where f.follower=(select id from me)
                    and f.followee=b.author_id and f.status='accepted') then 'friend' else 'unfollowed' end
                when exists (select 1 from public.follows f where f.follower = (select id from me)
                               and f.followee = b.author_id and f.status = 'accepted') then 'follow'
                else 'other' end as rel,
           -- how often I reacted to or commented on this person's posts lately
           coalesce(ia.affinity,0) as affinity,
           b.reposts - (exists(select from public.reposts r where r.post_id=b.id and r.profile_id=b.author_id))::int as earned_reposts,
           coalesce(vc.viewers, 0) as viewers, coalesce(vc.engaged, 0) as engaged,
           mv.first_seen as my_seen,
           exists (select 1 from public.likes l where l.post_id = b.id and l.user_id = (select id from me))
             or exists (select 1 from public.comments c where c.post_id = b.id and c.author_id = (select id from me)) as i_engaged,
           extract(epoch from (now() - b.created_at)) / 3600.0 as age_h
      from base b left join interactions ia on ia.author_id=b.author_id
      left join lateral public.post_view_counts(b.id) vc on (select yes from ranked_tab)
      left join public.post_views mv on mv.post_id = b.id and mv.profile_id = (select id from me)
  ),
  eligible as (
    select f.* from facts f
     where not (select yes from ranked_tab)
        or (f.rel <> 'unfollowed' and (f.rel in ('friend', 'follow')
        or (f.rel = 'me' and f.age_h < 48)
        or f.affinity > 0
        or f.boost > 1 or f.reach > 1
        or (f.rel = 'other' and (
              -- earned its place: real reactions, and not ignored by most people who saw it
              (f.likes + f.comments + f.earned_reposts >= 2
               and (f.viewers < 30 or (f.likes + 2 * f.comments + 3 * f.earned_reposts) * 1.0 / f.viewers >= 0.02))
              -- new: tried with about 4 in 10 people, until enough have seen it to judge
              or (f.age_h < 36 and f.viewers < 25
                  and abs(hashtext(f.id::text || coalesce((select id from me)::text, ''))::bigint) % 100 < 40)))))
  ),
  -- Reuse the score for author ordering and the final score without repeating its lookups.
  scored as materialized (
    select e.*,
      case when (select yes from ranked_tab) then
        -- "Show last" (a post or person set below 0.25) goes under everything else
        case when e.boost < 0.25 or e.reach < 0.25 then -1000000000 else 0 end
        -- how much it gets, and how well it does with the people who see it
        + power(1 + e.likes + 2 * e.comments + 3 * e.earned_reposts + 0.3 * e.engaged, 0.7)
          * (0.6 + least((e.likes + 2 * e.comments + 3 * e.earned_reposts + 1.0) / (e.viewers + 4), 1.5))
          -- staff "Show more" counts a lot
          * power(greatest(e.boost, 0.25), 1.6) * power(greatest(e.reach, 0.25), 1.6)
          * case e.rel when 'friend' then 1.8 when 'follow' then 1.4 when 'me' then 0.6 else 1 end
          * (1 + least(e.affinity, 10) * 0.08)
          * case when e.image_url is not null then 1.1 else 1 end
          -- already seen (more than 15 minutes ago, so pages don't shuffle while scrolling)
          * case when e.i_engaged then 0.25
                 when e.my_seen is not null and e.my_seen < now() - interval '15 minutes' then 0.4
                 else 1 end
          -- newer first; boosted posts fade slower
          / power(e.age_h / greatest(e.boost * e.reach, 1) + 3, 1.2)
      else extract(epoch from e.created_at) end as raw_score
      from eligible e
  ),
  spread as (
    -- one person's 2nd, 3rd... post in the feed counts less, so nobody fills it
    select s.*,
           case when (select yes from ranked_tab) and s.raw_score > 0
                then s.raw_score * power(0.55, row_number() over (partition by s.author_id order by s.raw_score desc, s.id desc) - 1)
                else s.raw_score end as final_score
      from scored s
  )
  select b.id, b.body, b.audience, b.image_url, b.created_at, b.community_id,
         b.author_id, b.username, b.display_name, b.avatar_url, b.verified, b.is_bot, b.is_page,
         b.likes, b.comments, b.reposts,
         exists (select 1 from public.likes l where l.post_id = b.id and l.user_id = (select id from me)),
         exists (select 1 from public.reposts r where r.post_id = b.id and r.profile_id = (select id from me)),
         b.final_score::double precision,
         (select l.kind from public.likes l where l.post_id = b.id and l.user_id = (select id from me)),
         array(select l.kind from public.likes l where l.post_id = b.id group by l.kind order by count(*) desc, min(l.created_at) limit 3),
         b.hidden_from_profile, b.feeling, b.location, b.quote_of, b.boost,
         coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name))
                     from public.post_tags t join public.profiles p on p.id = t.profile_id
                    where t.post_id = b.id and t.status = 'accepted'
                      and (p.id in (select id from mine) or (select admin from staff) or p.id not in (select id from blocks_me))), '[]'::jsonb),
         b.edited_at
    from spread b
   order by case when (select yes from ranked_tab) then b.final_score end desc,
            case when not (select yes from ranked_tab) then b.created_at end desc,
            b.id desc
   offset case when (select yes from ranked_tab) then greatest(coalesce(p_offset, 0), 0) else 0 end
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$function$;

revoke execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;
