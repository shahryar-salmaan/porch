-- 014: posting fixes and friends follow each other.
-- Safe to run more than once.
--
--  1. Making a post and asking for it back in one go (what both apps do) failed with
--     "new row violates row-level security policy": the "who can see this post" check
--     looks the post up by id, and it does not exist yet at that moment. Authors may now
--     always see posts by a profile or page they own (they could already, by switching
--     to it), checked straight from the row itself.
--  2. Quote posts: the rule compared the quoted post with itself, so quoting was always
--     refused. It now checks the post being quoted.
--  3. Friends follow each other. Accepting a friend request makes both follow the other.
--     The Following and Friends feeds show only people you follow, so unfollowing a
--     friend takes their posts out of those feeds (you stay friends).

-- ------------------------------------------------------------------ 1 + 2. posts
drop policy if exists "authors see own posts" on public.posts;
create policy "authors see own posts" on public.posts for select to authenticated
  using (public.owns(author_id));

-- Can this post be quoted? Public, not in a group, and visible to you.
create or replace function public.can_quote(p bigint)
returns boolean language sql stable security definer set search_path = public as $$
  select public.can_see_post(p)
     and coalesce((select q.audience = 'public' and q.community_id is null from public.posts q where q.id = p), false);
$$;
revoke execute on function public.can_quote(bigint) from public, anon;
grant execute on function public.can_quote(bigint) to authenticated;

drop policy if exists "create own posts" on public.posts;
create policy "create own posts" on public.posts for insert to authenticated
  with check (public.owns(author_id) and not public.is_banned() and not public.owner_banned(author_id)
              and (community_id is null or public.community_role(community_id) is not null)
              and boost = 1
              and (quote_of is null or public.can_quote(quote_of)));

-- ------------------------------------------------------------------ 3. friends follow each other
create or replace function public.friends_follow_each_other()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.status = 'accepted' and (tg_op = 'INSERT' or old.status is distinct from 'accepted') then
    insert into public.follows (follower, followee) values (new.requester, new.addressee)
      on conflict (follower, followee) do update set status = 'accepted';
    insert into public.follows (follower, followee) values (new.addressee, new.requester)
      on conflict (follower, followee) do update set status = 'accepted';
  end if;
  return new;
end;
$$;
revoke execute on function public.friends_follow_each_other() from public, anon, authenticated;

-- The first time this runs, friends who don't follow each other yet start to,
-- so the Following feed shows the same people as before. Later runs skip this,
-- so someone who unfollowed a friend stays unfollowed.
do $$
begin
  if not exists (select 1 from pg_trigger where tgname = 'friends_follow_each_other') then
    insert into public.follows (follower, followee)
      select requester, addressee from public.friendships where status = 'accepted'
      union
      select addressee, requester from public.friendships where status = 'accepted'
    on conflict (follower, followee) do update set status = 'accepted';
  end if;
end $$;

drop trigger if exists friends_follow_each_other on public.friendships;
create trigger friends_follow_each_other after insert or update of status on public.friendships
  for each row execute function public.friends_follow_each_other();

-- Feeds: Following and Friends only show people you follow.
drop function if exists public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int);
create function public.feed_posts(p_tab text default 'for_you', p_before timestamptz default null,
                                  p_limit int default 20, p_author uuid default null,
                                  p_community uuid default null, p_post bigint default null, p_offset int default 0)
returns table (id bigint, body text, audience text, image_url text, created_at timestamptz, community_id uuid,
               author_id uuid, author_username text, author_name text, author_avatar text, author_verified text,
               author_is_bot boolean, author_is_page boolean,
               like_count bigint, comment_count bigint, repost_count bigint,
               liked_by_me boolean, reposted_by_me boolean, score double precision,
               my_reaction text, top_reactions text[], hidden_from_profile boolean, feeling text, location text,
               quote_of bigint, boost real, tagged jsonb)
language sql stable security invoker set search_path = public as $$
  with me as (select public.me() as id),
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
  )
  select b.id, b.body, b.audience, b.image_url, b.created_at, b.community_id,
         b.author_id, b.username, b.display_name, b.avatar_url, b.verified, b.is_bot, b.is_page,
         b.likes, b.comments, b.reposts,
         exists (select 1 from public.likes l where l.post_id = b.id and l.user_id = (select id from me)),
         exists (select 1 from public.reposts r where r.post_id = b.id and r.profile_id = (select id from me)),
         -- fresh and popular first: engagement, boosted by staff, fading with age
         case when p_tab = 'for_you' and p_post is null and p_author is null and p_community is null then
           power(1 + b.likes + 2 * b.comments + 3 * b.reposts, 0.8) * b.boost * b.reach
             * case when b.author_id = (select id from me) then 0.5
                    when public.are_friends((select id from me), b.author_id) then 1.6
                    when exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = b.author_id) then 1.3
                    else 1 end
             / power(extract(epoch from (now() - b.created_at)) / 3600 + 2, 1.4)
         else extract(epoch from b.created_at) end,
         (select l.kind from public.likes l where l.post_id = b.id and l.user_id = (select id from me)),
         array(select l.kind from public.likes l where l.post_id = b.id group by l.kind order by count(*) desc limit 3),
         b.hidden_from_profile, b.feeling, b.location, b.quote_of, b.boost,
         coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name))
                     from public.post_tags t join public.profiles p on p.id = t.profile_id
                    where t.post_id = b.id and t.status = 'accepted'), '[]'::jsonb)
    from base b
   order by 19 desc
   offset greatest(coalesce(p_offset, 0), 0)
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$$;
revoke execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;
