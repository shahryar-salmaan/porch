-- 027: a smarter "For you" feed.
--
-- 1. post_views: which posts each person has seen, and for how long (only
--    while the post is on screen in the app). Each person can read only their
--    own rows; everyone else only ever sees totals per post.
-- 2. usage_days: minutes per day each person spends in the feed (for the
--    owner's activity numbers; only the person themselves can read their row).
-- 3. feed_posts, For you only:
--    - not every post qualifies: posts from friends, people you follow and
--      people you interact with always do; a stranger's post has to earn its
--      place (engagement), or it is new and shown to a sample of people to see
--      how they react; posts that many people scrolled past with no reaction drop out;
--    - posts that get reactions from the people who see them rank higher than
--      posts that are only seen;
--    - "Show more" (boost/reach above 1) counts much more, and those posts fade slower;
--    - posts you have already seen move down, so the feed feels fresh;
--    - one person can't fill the feed: their 2nd, 3rd... post counts less.
-- Safe to run more than once.

-- ------------------------------------------------------------------ 1. post views
create table if not exists public.post_views (
  profile_id  uuid not null references public.profiles (id) on delete cascade,
  post_id     bigint not null references public.posts (id) on delete cascade,
  first_seen  timestamptz not null default now(),
  last_seen   timestamptz not null default now(),
  views       int not null default 1,
  dwell_ms    int not null default 0,
  primary key (profile_id, post_id)
);
create index if not exists post_views_post_idx on public.post_views (post_id);
alter table public.post_views enable row level security;

drop policy if exists "people read their own views" on public.post_views;
create policy "people read their own views" on public.post_views for select to authenticated
  using (public.owns(profile_id));
revoke all on public.post_views from anon, authenticated;
grant select on public.post_views to authenticated;   -- writes only through record_post_views

-- ------------------------------------------------------------------ 2. time in the feed
create table if not exists public.usage_days (
  profile_id  uuid not null references public.profiles (id) on delete cascade,
  day         date not null default current_date,
  seconds     int not null default 0,
  primary key (profile_id, day)
);
alter table public.usage_days enable row level security;
drop policy if exists "people read their own usage" on public.usage_days;
create policy "people read their own usage" on public.usage_days for select to authenticated
  using (public.owns(profile_id));
revoke all on public.usage_days from anon, authenticated;
grant select on public.usage_days to authenticated;

-- The app sends a batch every few seconds: [{"id": 12, "ms": 2400}, ...] and the
-- seconds the feed was open since the last batch.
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
      join public.posts po on po.id = x.id and po.author_id <> v_me
    on conflict (profile_id, post_id) do update
       set views = v.views + case when v.last_seen < now() - interval '30 minutes' then 1 else 0 end,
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

-- Totals for one post: how many people saw it, and how many stayed on it a few seconds.
create or replace function public.post_view_counts(p_post bigint, out viewers int, out engaged int)
language sql stable security definer set search_path = public as $$
  select count(*)::int, count(*) filter (where dwell_ms >= 3000)::int
    from public.post_views where post_id = p_post;
$$;
revoke execute on function public.post_view_counts(bigint) from public, anon;
grant execute on function public.post_view_counts(bigint) to authenticated;

-- For the owner/admins: active people, minutes per person and posts seen, per day.
create or replace function public.admin_usage(p_days int default 14)
returns table (day date, active int, avg_minutes numeric, posts_seen bigint)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.has_perm('stats.view') then raise exception 'not_allowed'; end if;
  return query
    select d::date,
           (select count(*)::int from public.usage_days u where u.day = d::date),
           (select round(coalesce(avg(u.seconds), 0) / 60.0, 1) from public.usage_days u where u.day = d::date),
           (select count(*) from public.post_views v where v.first_seen::date = d::date)
      from generate_series(current_date - (least(greatest(coalesce(p_days, 14), 1), 90) - 1), current_date, interval '1 day') d
     order by 1;
end;
$$;
revoke execute on function public.admin_usage(int) from public, anon;
grant execute on function public.admin_usage(int) to authenticated;

-- ------------------------------------------------------------------ 3. the feed
create or replace function public.feed_posts(p_tab text default 'for_you', p_before timestamptz default null,
                                  p_limit int default 20, p_author uuid default null,
                                  p_community uuid default null, p_post bigint default null, p_offset int default 0)
returns table (id bigint, body text, audience text, image_url text, created_at timestamptz, community_id uuid,
               author_id uuid, author_username text, author_name text, author_avatar text, author_verified text,
               author_is_bot boolean, author_is_page boolean,
               like_count bigint, comment_count bigint, repost_count bigint,
               liked_by_me boolean, reposted_by_me boolean, score double precision,
               my_reaction text, top_reactions text[], hidden_from_profile boolean, feeling text, location text,
               quote_of bigint, boost real, tagged jsonb, edited_at timestamptz)
language sql stable security invoker set search_path = public as $$
  with me as (select public.me() as id),
  ranked_tab as (
    select (p_tab is null or p_tab not in ('friends', 'following'))
           and p_post is null and p_author is null and p_community is null as yes
  ),
  base as (
    select po.*, a.username, a.display_name, a.avatar_url, a.verified, a.is_bot, a.is_page, a.reach,
           (select count(*) from public.likes l where l.post_id = po.id) as likes,
           (select count(*) from public.comments c where c.post_id = po.id) as comments,
           (select count(*) from public.reposts r where r.post_id = po.id) as reposts
      from public.posts po
      join public.profiles a on a.id = po.author_id
     where (p_before is null or po.created_at < p_before)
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
             else po.created_at > now() - interval '30 days' and po.boost > 0 and a.reach > 0
                  and (po.community_id is null or (select privacy from public.communities c where c.id = po.community_id) = 'public')
           end
  ),
  -- For you only: who wrote it to me, how the post is doing, whether I've seen it.
  facts as (
    select b.*,
           case when b.author_id = (select id from me) then 'me'
                when public.are_friends((select id from me), b.author_id) then 'friend'
                when exists (select 1 from public.follows f where f.follower = (select id from me)
                               and f.followee = b.author_id and f.status = 'accepted') then 'follow'
                else 'other' end as rel,
           -- how often I reacted to or commented on this person's posts lately
           ((select count(*) from public.likes l join public.posts p2 on p2.id = l.post_id
              where l.user_id = (select id from me) and p2.author_id = b.author_id and l.created_at > now() - interval '60 days')
            + 2 * (select count(*) from public.comments c join public.posts p2 on p2.id = c.post_id
              where c.author_id = (select id from me) and p2.author_id = b.author_id and c.created_at > now() - interval '60 days'))::int as affinity,
           coalesce(vc.viewers, 0) as viewers, coalesce(vc.engaged, 0) as engaged,
           mv.first_seen as my_seen,
           exists (select 1 from public.likes l where l.post_id = b.id and l.user_id = (select id from me))
             or exists (select 1 from public.comments c where c.post_id = b.id and c.author_id = (select id from me)) as i_engaged,
           extract(epoch from (now() - b.created_at)) / 3600.0 as age_h
      from base b
      left join lateral public.post_view_counts(b.id) vc on (select yes from ranked_tab)
      left join public.post_views mv on mv.post_id = b.id and mv.profile_id = (select id from me)
  ),
  eligible as (
    select f.* from facts f
     where not (select yes from ranked_tab)
        or f.rel in ('friend', 'follow')
        or (f.rel = 'me' and f.age_h < 48)
        or f.affinity > 0
        or f.boost > 1 or f.reach > 1
        or (f.rel = 'other' and (
              -- earned its place: real reactions, and not ignored by most people who saw it
              (f.likes + f.comments + f.reposts >= 2
               and (f.viewers < 30 or (f.likes + 2 * f.comments + 3 * f.reposts) * 1.0 / f.viewers >= 0.02))
              -- new: tried with about 4 in 10 people, until enough have seen it to judge
              or (f.age_h < 36 and f.viewers < 25
                  and abs(hashtext(f.id::text || coalesce((select id from me)::text, ''))) % 100 < 40)))
  ),
  scored as (
    select e.*,
      case when (select yes from ranked_tab) then
        -- "Show last" (a post or person set below 0.25) goes under everything else
        case when e.boost < 0.25 or e.reach < 0.25 then -1000000000 else 0 end
        -- how much it gets, and how well it does with the people who see it
        + power(1 + e.likes + 2 * e.comments + 3 * e.reposts + 0.3 * e.engaged, 0.7)
          * (0.6 + least((e.likes + 2 * e.comments + 3 * e.reposts + 1.0) / (e.viewers + 4), 1.5))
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
                then s.raw_score * power(0.55, row_number() over (partition by s.author_id order by s.raw_score desc) - 1)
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
         array(select l.kind from public.likes l where l.post_id = b.id group by l.kind order by count(*) desc limit 3),
         b.hidden_from_profile, b.feeling, b.location, b.quote_of, b.boost,
         coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name))
                     from public.post_tags t join public.profiles p on p.id = t.profile_id
                    where t.post_id = b.id and t.status = 'accepted'), '[]'::jsonb),
         b.edited_at
    from spread b
   order by 19 desc, b.id desc
   offset greatest(coalesce(p_offset, 0), 0)
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$$;
revoke execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;
