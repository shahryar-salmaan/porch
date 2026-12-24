-- 124: room for many more people. Tried with 10,000 made-up people, 30,000 posts and a million messages.
--  * Feeds and profiles: a short list of posts is picked first and only those get the privacy check, counting and
--    scoring (it was every post in Porch, seconds each time).
--  * Sending a message: the "too fast?" check finds your last minute through an index (it read every message ever sent).
--  * People you may know: looks closely at likely people only (it was everybody).
-- Who may see what does not change. Safe to run more than once.
begin;

create index if not exists messages_sender_recent on public.messages (sender_id, created_at desc);
create index if not exists posts_author_recent on public.posts (author_id, created_at desc);
create index if not exists posts_boosted on public.posts (created_at desc) where boost > 1;
create index if not exists likes_user_recent on public.likes (user_id, created_at desc);
create index if not exists likes_recent on public.likes (created_at desc);
create index if not exists comments_author_recent on public.comments (author_id, created_at desc);
create index if not exists comments_recent on public.comments (created_at desc);

-- What is popular now: worked out every 5 minutes for everybody, instead of by everybody. Only post numbers and points;
-- nobody reads it but the feed.
create table if not exists public.feed_popular (post_id bigint primary key references public.posts(id) on delete cascade, points int not null);
alter table public.feed_popular enable row level security;
revoke all on public.feed_popular from public, anon, authenticated;

create or replace function public.refresh_feed_popular() returns void
language sql security definer set search_path = public as $function$
  with top as materialized (
    select x.post_id, sum(x.n)::int as points from (
      select post_id, count(*) as n from public.likes where created_at > now() - interval '3 days' group by post_id
      union all
      select post_id, 2 * count(*) from public.comments where created_at > now() - interval '3 days' group by post_id) x
      join public.posts p on p.id = x.post_id
     where p.created_at > now() - interval '30 days' and p.audience = 'public' and p.boost > 0
     group by x.post_id order by 2 desc, 1 desc limit 300),
  gone as (delete from public.feed_popular f where not exists (select 1 from top t where t.post_id = f.post_id))
  insert into public.feed_popular as f (post_id, points) select post_id, points from top
  on conflict (post_id) do update set points = excluded.points where f.points <> excluded.points;
$function$;
revoke execute on function public.refresh_feed_popular() from public, anon, authenticated;
select public.refresh_feed_popular();

-- The most followed people, for "People you may know", once an hour. Read by that function only.
create table if not exists public.popular_people (profile_id uuid primary key references public.profiles(id) on delete cascade, followers int not null);
alter table public.popular_people enable row level security;
revoke all on public.popular_people from public, anon, authenticated;
create index if not exists profiles_newest on public.profiles (created_at desc);
create or replace function public.refresh_popular_people() returns void
language sql security definer set search_path = public as $function$
  with top as materialized (
    select f.followee as id, count(*)::int as n from public.follows f where f.status = 'accepted'
     group by 1 order by 2 desc, 1 limit 200),
  gone as (delete from public.popular_people w where not exists (select 1 from top t where t.id = w.profile_id))
  insert into public.popular_people as w (profile_id, followers) select id, n from top
  on conflict (profile_id) do update set followers = excluded.followers where w.followers <> excluded.followers;
$function$;
revoke execute on function public.refresh_popular_people() from public, anon, authenticated;
select public.refresh_popular_people();

do $$ begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-feed-popular', '*/5 * * * *', 'select public.refresh_feed_popular()');
    perform cron.schedule('porch-popular-people', '17 * * * *', 'select public.refresh_popular_people()');
  end if;
end $$;

CREATE OR REPLACE FUNCTION public.feed_posts(p_tab text DEFAULT 'for_you'::text, p_before timestamp with time zone DEFAULT NULL::timestamp with time zone, p_limit integer DEFAULT 20, p_author uuid DEFAULT NULL::uuid, p_community uuid DEFAULT NULL::uuid, p_post bigint DEFAULT NULL::bigint, p_offset integer DEFAULT 0)
 RETURNS TABLE(id bigint, body text, audience text, image_url text, created_at timestamp with time zone, community_id uuid, author_id uuid, author_username text, author_name text, author_avatar text, author_verified text, author_is_bot boolean, author_is_page boolean, like_count bigint, comment_count bigint, repost_count bigint, liked_by_me boolean, reposted_by_me boolean, score double precision, my_reaction text, top_reactions text[], hidden_from_profile boolean, feeling text, location text, quote_of bigint, boost real, tagged jsonb, edited_at timestamp with time zone)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  with me as (select public.me() as id),
  -- (110) When this visit to For You began: posts you saw before it count as seen, the ones you scroll past
  -- now don't, so pages don't shuffle under you. Apps start a visit with 'infinity' (= now) and send back the
  -- ranked_at they got; older apps send nothing and keep the 15 minutes they had.
  visit as materialized (
    select case when p_before is null then now() - interval '15 minutes'
                else greatest(least(p_before, now()), now() - interval '1 day') end as at),
  people as materialized (select f.followee as id from public.follows f where f.follower = (select id from me) and f.status = 'accepted'),
  -- (078) What the privacy rules used to work out once per row, worked out once:
  -- the profiles and pages you own, whether you're an admin, and blocks involving you.
  mine as materialized (select public.my_profile_ids() as id),
  staff as materialized (select public.is_admin() as admin),
  -- (093) once, not once per post
  reports_ok as materialized (select public.has_perm('reports.view') as yes),
  blocks_me as materialized (select b.blocker as id from public.blocks b where b.blocked = (select id from me)),
  in_block as materialized (
    select case when b.blocker = (select id from me) then b.blocked else b.blocker end as id
      from public.blocks b where b.blocker = (select id from me) or b.blocked = (select id from me)),
  -- (112) Interested / Not interested, added up for each author; an answer counts for 90 days
  wishes as materialized (
    select w.author, sum(w.value)::int as wants from public.feed_interest w
     where w.viewer = (select id from me) and w.value <> 0 and w.created_at > now() - interval '90 days' group by w.author),
  ranked_tab as (
    select (p_tab is null or p_tab not in ('friends', 'following'))
           and p_post is null and p_author is null and p_community is null as yes
  ),
  -- (124) The posts worth looking at. Before, the "may you see it?" check ran on every post in Porch for every page:
  -- fine with a few hundred posts, seconds with thousands. Now a short list is picked first with cheap index lookups,
  -- and only those are checked, counted and scored below. The rules below still decide; this only narrows.
  pool as materialized (
    -- For You: the newest, the newest from people you follow, what is popular, what staff pushed
    (select po.id from public.posts po where (select yes from ranked_tab)
        and po.created_at > now() - interval '30 days' and po.audience = 'public' and po.boost > 0
      order by po.created_at desc limit 300)
    union
    -- posts for some people only (you may be one of them; checked below)
    (select po.id from public.posts po where (select yes from ranked_tab)
        and po.created_at > now() - interval '30 days' and po.audience not in ('public', 'only_me') and po.boost > 0
      order by po.created_at desc limit 100)
    union
    (select n.id from people pe cross join lateral (
        select po.id, po.created_at from public.posts po where po.author_id = pe.id and po.created_at > now() - interval '30 days'
         order by po.created_at desc limit 20) n
      where (select yes from ranked_tab) order by n.created_at desc limit 200)
    union
    (select po.id from public.posts po where (select yes from ranked_tab) and po.author_id = (select id from me)
        and po.created_at > now() - interval '30 days' order by po.created_at desc limit 20)
    union
    (select h.post_id from public.feed_popular h where (select yes from ranked_tab) order by h.points desc limit 150)
    union
    (select po.id from public.posts po where (select yes from ranked_tab) and po.boost > 1
        and po.created_at > now() - interval '30 days' order by po.created_at desc limit 50)
    union
    -- Everything else is by date: newest first, checked one at a time until the page is full
    (select x.id from (
        select po.id, po.author_id, po.created_at from (
          select p_post as id where p_post is not null
          union all
          select q.id from (select o.id from public.posts o where p_post is null and o.community_id = p_community
                              and (p_before is null or o.created_at < p_before) order by o.created_at desc offset 0) q
          union all
          select o.id from public.posts o where p_post is null and p_community is null and o.author_id = p_author and o.community_id is null
             and (not o.hidden_from_profile or o.author_id = (select id from me))
          union all
          select t.post_id from public.post_tags t where p_post is null and p_community is null and t.profile_id = p_author
             and t.status = 'accepted' and not exists (select 1 from public.posts o where o.id = t.post_id
                  and (o.community_id is not null or (o.author_id = p_author and (not o.hidden_from_profile or o.author_id = (select id from me)))))
          union all
          select o.id from (select id from people union select id from me) w join public.posts o on o.author_id = w.id
           where p_post is null and p_community is null and p_author is null and p_tab in ('friends', 'following') and o.community_id is null
             and not exists (select 1 from public.feed_hides h where h.viewer = (select id from me) and h.post_id = o.id)
             and not exists (select 1 from public.feed_snoozes z where z.viewer = (select id from me) and z.author = o.author_id and z.until > now())
        ) i join public.posts po on po.id = i.id
        where p_before is null or po.created_at < p_before
        order by po.created_at desc, po.id desc offset 0) x
      where not (select yes from ranked_tab)
        and (p_post is not null or p_author is not null or p_community is not null or p_tab <> 'friends'
             or x.author_id = (select id from me) or public.are_friends((select id from me), x.author_id))
        and (x.author_id in (select id from mine) or (select admin from staff) or x.author_id not in (select id from blocks_me))
        and (public.can_see_post_as((select id from me), x.id) or x.author_id in (select id from mine)
             or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = x.id)))
      limit least(greatest(coalesce(p_limit, 20), 1), 50) + greatest(coalesce(p_offset, 0), 0))
  ),
  visible_posts as not materialized (
    select po.* from pool join public.posts po using (id)
     -- Make the ranked date bound usable before per-row visibility work.
     where po.created_at >= (select case when yes then now() - interval '30 days' else '-infinity'::timestamptz end from ranked_tab)
       and (p_before is null or (select yes from ranked_tab) or po.created_at < p_before)
       -- (087) feeds only: not posts you hid, not people you snoozed
       and (p_post is not null or p_author is not null or p_community is not null or (
             not exists (select 1 from public.feed_hides h where h.viewer = (select id from me) and h.post_id = po.id)
         and not exists (select 1 from public.feed_snoozes z where z.viewer = (select id from me)
                           and z.author = po.author_id and z.until > now())))
       -- the posts rules: one check per post (078)
       and ((public.can_see_post_as((select id from me), po.id)
            or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = po.id))) or po.author_id in (select id from mine))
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
             -- For you: the last 30 days, public groups included, not staff-hidden posts, not ones you said no to (112)
             else not exists (select from public.feed_interest w where w.viewer = (select id from me) and w.post_id = po.id and w.value = -1)
                  and not exists(select from public.feed_unfollows u where u.viewer=(select id from me) and u.author=po.author_id)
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
      select p.author_id, 1 weight from (select k.post_id from public.likes k where (select yes from ranked_tab) and k.user_id=(select id from me)
            and k.created_at > now()-interval '60 days' order by k.created_at desc limit 200) l join public.posts p on p.id=l.post_id   -- (124) your latest 200 are plenty
        where true
          and (public.can_see_post_as((select id from me), p.id)
            or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = p.id)))   -- only posts you can still see, as the likes and comments rules required (078)
      union all
      select p.author_id, 2 from (select k.post_id from public.comments k where (select yes from ranked_tab) and k.author_id=(select id from me)
            and k.created_at > now()-interval '60 days' order by k.created_at desc limit 100) c join public.posts p on p.id=c.post_id
        where true
          and (public.can_see_post_as((select id from me), p.id)
            or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = p.id)))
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
           coalesce(w.wants, 0) as wants,
           -- (112) hours since you last saw it, before this visit; the visit itself doesn't count, so pages hold still
           case when mv.first_seen is null then 24 else greatest(extract(epoch from (select at from visit)
             - case when mv.last_seen >= (select at from visit) then coalesce(mv.prev_seen, mv.first_seen) else mv.last_seen end) / 3600.0, 0) end as away_h,
           b.reposts - (exists(select from public.reposts r where r.post_id=b.id and r.profile_id=b.author_id))::int as earned_reposts,
           coalesce(vc.viewers, 0) as viewers, coalesce(vc.engaged, 0) as engaged,
           mv.first_seen < (select at from visit) as seen,
           -- visits it was shown in before this one
           greatest(mv.views - (mv.last_seen >= (select at from visit))::int, 1) as shown,
           -- (110) it may come back: seen 12 hours ago or more, at most twice, and only with news
           (mv.last_seen < (select at from visit) - interval '12 hours' or mv.last_seen >= (select at from visit)) and mv.views < 4 as rested,
           case when (select yes from ranked_tab) and mv.first_seen < (select at from visit) and b.created_at > now() - interval '7 days'
                then (select count(*) + count(*) filter (where c.author_id in (select id from people))
                        from public.comments c where c.post_id = b.id and c.author_id <> (select id from me)
                         and c.created_at > least(mv.last_seen, (select at from visit) - interval '12 hours') and c.created_at < (select at from visit)
                         and c.author_id not in (select id from in_block))
                else 0 end as news,
           case when (select yes from ranked_tab)
                then (select count(*) from public.likes l where l.post_id = b.id and l.user_id <> b.author_id and l.user_id in (select id from people)) else 0 end as liked_by_mine,
           exists (select 1 from public.likes l where l.post_id = b.id and l.user_id = (select id from me)
                     and (l.created_at < (select at from visit) or not (select yes from ranked_tab)))
             or exists (select 1 from public.comments c where c.post_id = b.id and c.author_id = (select id from me)
                     and (c.created_at < (select at from visit) or not (select yes from ranked_tab))) as i_engaged,
           extract(epoch from (now() - b.created_at)) / 3600.0 as age_h
      from base b left join interactions ia on ia.author_id=b.author_id
      left join wishes w on w.author = b.author_id
      -- (119) counted straight away: these posts passed the "may you see it" check above, asking again took most of the time
      left join lateral (select count(*)::int as viewers, (count(*) filter (where x.dwell_ms >= 3000))::int as engaged
                           from public.post_views x where x.post_id = b.id) vc on (select yes from ranked_tab)
      left join public.post_views mv on mv.post_id = b.id and mv.profile_id = (select id from me)
  ),
  eligible as (
    select f.*,
           f.rel in ('friend', 'follow', 'me')
        or f.affinity > 0 or f.wants > 0
        or f.boost > 1 or f.reach > 1
              -- earned its place: real reactions, and not ignored by most people who saw it
        or (f.likes + f.comments + f.earned_reposts >= 2
               and (f.viewers < 30 or (f.likes + 2 * f.comments + 3 * f.earned_reposts) * 1.0 / f.viewers >= 0.02))
              -- new: tried with about 4 in 10 people, until enough have seen it to judge
        or (f.age_h < 36 and f.viewers < 25
                  and abs(hashtext(f.id::text || coalesce((select id from me)::text, ''))::bigint) % 100 < 40) as earned,
           coalesce(f.seen, false) or f.i_engaged as seen_before,
           coalesce(f.seen and f.rested and (f.news >= 2 or f.boost > 1), false) as back
      from facts f
     where not (select yes from ranked_tab)
        or (f.rel <> 'unfollowed' and (f.rel <> 'me' or f.age_h < 48)
            -- (112) two Not interested about someone you don't follow: no more of them here
            and (f.wants > -2 or f.rel <> 'other'))
  ),
  -- (110) Which part of For You a post belongs to:
  --   0 new to you, or seen but back with news    1 too new to have earned a place: shown once 0 runs out
  --   2 seen before (under "You're all caught up")    3 "Show last"    null not at all
  parts as (
    select e.*,
           case when not (select yes from ranked_tab) then 0
                when not e.earned and (e.seen_before or e.age_h >= 72 or e.viewers >= 25) then null
                when e.boost < 0.25 or e.reach < 0.25 then 3
                when e.rel = 'me' then case when e.age_h < 3 then 0 else 2 end
                when e.back then 0
                when e.seen_before then 2
                when e.earned then 0
                else 1 end as part
      from eligible e
  ),
  -- Reuse the score for author ordering and the final score without repeating its lookups.
  scored as materialized (
    select e.*,
      case when (select yes from ranked_tab) then
        -- how much it gets, and how well it does with the people who see it
        power(1 + e.likes + 2 * e.comments + 3 * e.earned_reposts + 0.3 * e.engaged, 0.7)
          * (0.6 + least((e.likes + 2 * e.comments + 3 * e.earned_reposts + 1.0) / (e.viewers + 4), 1.5))
          -- staff "Show more" counts a lot
          * power(greatest(e.boost, 0.25), 1.6) * power(greatest(e.reach, 0.25), 1.6)
          * case e.rel when 'friend' then 1.8 when 'follow' then 1.4 when 'me' then 0.6 else 1 end
          * (1 + least(e.affinity, 10) * 0.08)
          -- (112) what you said about this person's posts
          * case when e.wants > 0 then 1 + 0.5 * least(e.wants, 3) else power(0.4, least(-e.wants, 3)) end
          -- (110) people you follow liked it
          * (1 + least(e.liked_by_mine, 3) * 0.12)
          * case when e.image_url is not null then 1.1 else 1 end
          -- (110) seen before: sinks each time it was shown, and more if you already reacted
          * case when e.back then 0.6
                 when e.seen_before then power(0.5, coalesce(e.shown, 1) - 1) * case when e.i_engaged then 0.5 else 1 end
                 else 1 end
          -- (112) under the line: what you haven't seen for longest first, so it isn't the same list each time
          * case when e.seen_before and not e.back then least((e.away_h + 0.5) / 24, 1) else 1 end
          -- newer first; boosted posts fade slower, and under the line age matters less (112)
          / power(e.age_h / greatest(e.boost * e.reach, 1) + 3, case when e.seen_before and not e.back then 0.7 else 1.2 end)
      else extract(epoch from e.created_at) end as raw_score
      from parts e where e.part is not null
  ),
  spread as (
    -- one person's 2nd, 3rd... post in the same part counts less, so nobody fills it
    select s.*,
           case when (select yes from ranked_tab)
                then s.raw_score * power(0.55, row_number() over (partition by s.author_id, s.part order by s.raw_score desc, s.id desc) - 1)
                     - (array[0, 1e4, 1e6, 1e9])[s.part + 1]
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

CREATE OR REPLACE FUNCTION public.people_suggestions(p_limit integer DEFAULT 20)
 RETURNS TABLE(id uuid, username text, display_name text, avatar_url text, verified text, is_private boolean, reason text, reason_name text, mutual_count integer)
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  with me as (select public.me() as id),
  my_friends as materialized (
    select case when f.requester = (select id from me) then f.addressee else f.requester end as id
      from public.friendships f
     where f.status = 'accepted' and (select id from me) in (f.requester, f.addressee)),
  my_follows as materialized (
    select f.followee as id from public.follows f where f.follower = (select id from me) and f.status = 'accepted'),
  my_blocks as materialized (
    select case when b.blocker = (select id from me) then b.blocked else b.blocker end as id
      from public.blocks b where (select id from me) in (b.blocker, b.blocked)),
  -- (119) Whose lists you may see, worked out once for everybody: the same rule as can_see_list()
  lists as materialized (
    select p.id,
           case p.friends_list_visibility when 'everyone' then true when 'friends' then fr.yes else false end as friends,
           case p.follows_list_visibility when 'everyone' then true when 'friends' then fr.yes else false end as follows
      from public.profiles p
      cross join lateral (select exists (select 1 from my_friends f where f.id = p.id) as yes) fr
     where (select id from me) is not null and p.id <> (select id from me)
       and not exists (select 1 from my_blocks b where b.id = p.id)
       and (not coalesce(p.is_private, false) or fr.yes or exists (select 1 from my_follows f where f.id = p.id))
    union all select (select id from me), true, true where (select id from me) is not null),
  links as (
    -- friends of friends, through friends whose list you may see
    select case when f.requester = mf.id then f.addressee else f.requester end as cand, mf.id as via, 'fof' as kind
      from my_friends mf
      join public.friendships f on f.status = 'accepted' and mf.id in (f.requester, f.addressee)
     where exists (select 1 from lists o where o.id = mf.id and o.friends)
    union all
    -- people followed by people you follow
    select fo.followee, mf.id, 'fbf'
      from my_follows mf
      join public.follows fo on fo.follower = mf.id and fo.status = 'accepted'
     where exists (select 1 from lists o where o.id = mf.id and o.follows)
    union all
    -- people who follow you
    select f.follower, null, 'fyou'
      from public.follows f where f.followee = (select id from me) and f.status = 'accepted'),
  scored as (
    select l.cand,
           count(distinct l.via) filter (where l.kind = 'fof') as mutual,
           count(distinct l.via) filter (where l.kind = 'fbf') as followed,
           bool_or(l.kind = 'fyou') as follows_you,
           (array_agg(l.via) filter (where l.kind = 'fof'))[1] as fof_via,
           (array_agg(l.via) filter (where l.kind = 'fbf'))[1] as fbf_via
      from links l
     -- a connection counts only if the suggested person's own list allows you to see it
     where l.kind = 'fyou'
        or (l.kind = 'fof' and l.cand in (select o.id from lists o where o.friends))
        or (l.kind = 'fbf' and l.cand in (select o.id from lists o where o.follows))
     group by l.cand),
  -- (124) Only people who could make the list are looked at closely: your closest connections, the newest and the
  -- most followed. Before, it was everybody in Porch.
  worth as materialized (
    (select s.cand as id from scored s
      order by case when s.follows_you then 4 else 0 end + 3 * s.mutual + 1.5 * least(s.followed, 5) desc, s.cand limit 400)
    union (select n.id from public.profiles n where not n.is_bot and not n.is_page order by n.created_at desc limit 200)
    union (select w.profile_id from public.popular_people w)),
  pool as (
    select p.*, s.mutual, s.followed, s.follows_you, s.fof_via, s.fbf_via,
           (select count(*) from public.follows f where f.followee = p.id and f.status = 'accepted') as followers
      from worth join public.profiles p on p.id = worth.id
      left join scored s on s.cand = p.id
     where p.id <> (select id from me)
       and p.id not in (select public.my_profile_ids())
       and not p.is_bot and not p.is_page
       and not public.owner_banned(p.id)
       and not exists (select 1 from my_blocks b where b.id = p.id)
       and not exists (select 1 from my_friends f where f.id = p.id)
       and not exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = p.id)
       and not exists (select 1 from public.friendships f
                        where (f.requester = (select id from me) and f.addressee = p.id)
                           or (f.addressee = (select id from me) and f.requester = p.id))
       and not exists (select 1 from public.suggestion_hides h where h.profile_id = (select id from me) and h.hidden = p.id))
  select x.id, x.username, x.display_name, x.avatar_url, x.verified, x.is_private,
         case when coalesce(x.follows_you, false) then 'follows_you'
              when coalesce(x.mutual, 0) > 0 then 'mutual'
              when coalesce(x.followed, 0) > 0 then 'followed_by'
              when x.created_at > now() - interval '14 days' then 'new'
              else 'popular' end,
         case when coalesce(x.follows_you, false) then null
              when coalesce(x.mutual, 0) > 0 then (select display_name from public.profiles where id = x.fof_via)
              when coalesce(x.followed, 0) > 0 then (select display_name from public.profiles where id = x.fbf_via)
              else null end,
         coalesce(x.mutual, 0)::int
    from pool x
   order by case when coalesce(x.follows_you, false) then 4 else 0 end
            + 3 * coalesce(x.mutual, 0)
            + 1.5 * least(coalesce(x.followed, 0), 5)
            + case when x.avatar_url is not null then 0.5 else 0 end
            + case when x.created_at > now() - interval '14 days' then 0.7 else 0 end
            + 0.4 * least(ln(1 + x.followers), 3) desc,
            x.created_at desc
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$function$;

revoke execute on function public.people_suggestions(int), public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.people_suggestions(int), public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;

commit;
