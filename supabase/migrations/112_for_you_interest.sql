-- 112: For You learns what you like, and doesn't run dry.
--
--   1. Interested / Not interested, in the post menu, and asked under a post now and then. Interested: more from
--      that person, also when you don't follow them. Not interested: that post leaves For You and the person's
--      posts sink; after two of them, someone you don't follow is gone from it. Answers count for 90 days, only
--      you can see them, and the other person is never told.
--   2. A post shown on 4 visits used to leave For You for good, so people who read a lot were left with a handful
--      of posts and then nothing. Now it stays, under "You're all caught up" only, and near the very end.
--   3. Under that line: what you saw least often and haven't seen for longest comes first, so it isn't the same
--      list every time. Each visit a post is shown again it sinks.
--   4. A post you saw goes back up with 2 new comments (was 3); one by someone you follow counts double, as before.
--
-- Tested on real reactions before writing this: other ways to order the new posts were no better, so that stays.
-- Needs 110. Safe to run more than once.

create table if not exists public.feed_interest (
  viewer     uuid     not null references public.profiles (id) on delete cascade,
  post_id    bigint   not null references public.posts (id) on delete cascade,
  author     uuid     not null references public.profiles (id) on delete cascade,
  value      smallint not null check (value in (-1, 0, 1)),   -- 1 interested, -1 not, 0 closed the question
  created_at timestamptz not null default now(),
  primary key (viewer, post_id)
);
create index if not exists feed_interest_author_idx on public.feed_interest (author);
create index if not exists feed_interest_post_idx on public.feed_interest (post_id);
alter table public.feed_interest enable row level security;
revoke all on public.feed_interest from public, anon, authenticated;
grant select, delete on public.feed_interest to authenticated;   -- added only through set_feed_interest
drop policy if exists "your interests" on public.feed_interest;
create policy "your interests" on public.feed_interest for select to authenticated using (public.owns(viewer));
drop policy if exists "forget your interests" on public.feed_interest;
create policy "forget your interests" on public.feed_interest for delete to authenticated using (public.owns(viewer));

-- 1 interested, -1 not interested, 0 closed the question, null takes the answer back.
create or replace function public.set_feed_interest(p_post bigint, p_value int default null)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_author uuid;
begin
  if v_me is null then raise exception 'Please sign in' using errcode = '42501'; end if;
  if p_value is null then delete from public.feed_interest where viewer = v_me and post_id = p_post; return; end if;
  if p_value not in (-1, 0, 1) then raise exception 'Unknown answer' using errcode = '22023'; end if;
  select author_id into v_author from public.posts where id = p_post and public.can_see_post(p_post);
  if v_author is null then raise exception 'This post is no longer available' using errcode = 'P0002'; end if;
  if v_author = v_me then return; end if;
  insert into public.feed_interest (viewer, post_id, author, value) values (v_me, p_post, v_author, p_value)
    on conflict (viewer, post_id) do update set value = excluded.value, created_at = now();
end $$;
revoke all on function public.set_feed_interest(bigint, int) from public, anon;
grant execute on function public.set_feed_interest(bigint, int) to authenticated;

-- When you saw a post the time before: seeing it again must not move it while you scroll.
alter table public.post_views add column if not exists prev_seen timestamptz;

create or replace function public.record_post_views(p_items jsonb, p_seconds int default 0)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if v_me is null then return; end if;
  if p_items is not null and jsonb_typeof(p_items) = 'array' then
    insert into public.post_views as v (profile_id, post_id, dwell_ms)
    select v_me, x.id, least(greatest(coalesce(x.ms, 0), 0), 60000)
      from (select distinct on ((e->>'id')::bigint) (e->>'id')::bigint as id, (e->>'ms')::int as ms
              from jsonb_array_elements(p_items) with ordinality as t(e, n)
             where jsonb_typeof(e) = 'object' and (e->>'id') ~ '^[0-9]{1,18}$'
               and coalesce(e->>'ms', '0') ~ '^[0-9]{1,9}$' and n <= 100) x
      join public.posts po on po.id = x.id and po.author_id <> v_me and public.can_see_post(x.id)
    on conflict (profile_id, post_id) do update
       set views = v.views + case when v.last_seen < now() - interval '30 minutes' then 1 else 0 end,
           prev_seen = case when v.last_seen < now() - interval '1 minute' then v.last_seen else v.prev_seen end,
           last_seen = now(),
           dwell_ms = least(v.dwell_ms + excluded.dwell_ms, 600000);
  end if;
  if coalesce(p_seconds, 0) > 0 then
    insert into public.usage_days as u (profile_id, day, seconds)
    values (v_me, current_date, least(p_seconds, 120))
    on conflict (profile_id, day) do update set seconds = least(u.seconds + least(excluded.seconds, 120), 86400);
  end if;
end;
$$;
revoke execute on function public.record_post_views(jsonb, int) from public, anon;
grant execute on function public.record_post_views(jsonb, int) to authenticated;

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
  visible_posts as not materialized (
    select po.* from public.posts po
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
      select p.author_id, 1 weight from public.likes l join public.posts p on p.id=l.post_id
        where (select yes from ranked_tab) and l.user_id=(select id from me) and l.created_at > now()-interval '60 days'
          and (public.can_see_post_as((select id from me), p.id)
            or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = p.id)))   -- only posts you can still see, as the likes and comments rules required (078)
      union all
      select p.author_id, 2 from public.comments c join public.posts p on p.id=c.post_id
        where (select yes from ranked_tab) and c.author_id=(select id from me) and c.created_at > now()-interval '60 days'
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
      left join lateral public.post_view_counts(b.id) vc on (select yes from ranked_tab)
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

create or replace function public.feed_posts_with_photos(p_tab text default 'for_you', p_before timestamptz default null, p_limit int default 20, p_author uuid default null, p_community uuid default null, p_post bigint default null, p_offset int default 0)
returns jsonb
language sql
stable
security definer
set search_path to 'public'
as $function$
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality')
    || jsonb_build_object('additional_image_urls', p.additional_image_urls, 'bookmark_id', b.id,
                          'poll', public.poll_view(f.id),   -- null when the post has no poll (a quick key lookup)
                          'gift_coins', coalesce(g.coins, 0))
    -- (110) For You only: when this visit began (sent back for the next page), whether the post is one you
    -- saw before, and whether it is back because people wrote new comments
    || case when p_post is null and p_author is null and p_community is null and coalesce(p_tab, '') not in ('friends', 'following')
            then jsonb_build_object('ranked_at', vi.at, 'again', f.score between -1000000 and -500000,
                 'back', f.score > -5000 and exists (select 1 from public.post_views v join public.comments c on c.post_id = v.post_id
                          where v.post_id = f.id and v.profile_id = public.me() and v.first_seen < vi.at
                            and c.author_id <> v.profile_id and c.created_at > least(v.last_seen, vi.at - interval '12 hours')),
                 -- (112) a post to ask "Interested?" about: new to you, by someone you don't follow and gave no answer about
                 -- lately; not after three answers in a day. The app asks about one now and then.
                 'ask', f.score > -5000 and f.my_reaction is null and q.few and f.author_id <> q.me
                        and not exists (select 1 from public.follows w where w.follower = q.me and w.followee = f.author_id)
                        and not exists (select 1 from public.post_views v where v.post_id = f.id and v.profile_id = q.me and v.first_seen < vi.at)
                        and not exists (select 1 from public.feed_interest w where w.viewer = q.me and w.author = f.author_id and w.created_at > now() - interval '30 days'))
            else '{}'::jsonb end
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  cross join (select case when p_before is null then now() - interval '15 minutes' else greatest(least(p_before, now()), now() - interval '1 day') end as at) vi
  cross join (select m.id as me, (select count(*) from public.feed_interest w where w.viewer = m.id and w.created_at > now() - interval '20 hours') < 3 as few
                from (select public.me() as id) m) q
  join public.posts p on p.id = f.id
  left join public.post_gift_totals g on g.post_id = f.id
  left join public.post_bookmarks b on b.post_id = f.id and b.profile_id = (select public.me());
$function$;

revoke all on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int),
  public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int),
  public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;
