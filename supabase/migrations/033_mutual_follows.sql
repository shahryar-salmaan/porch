-- Run after 032. Preserve existing follow choices, including every unfollow.
-- The friendships table remains a derived index for older feed and privacy functions.
begin;
lock table public.follows, public.friendships in share row exclusive mode;
drop trigger if exists notify_friendship on public.friendships;
drop trigger if exists friend_request_follows on public.friendships;
drop trigger if exists accept_follow_on_friendship on public.friendships;
-- Keep this trigger's name as migration 014's "already backfilled" marker.
alter table public.friendships disable trigger friends_follow_each_other;
revoke insert,update,delete on public.friendships from authenticated,anon;
revoke update(status) on public.friendships from authenticated,anon;
delete from public.notifications where kind='friend_request';
-- Remember a previously unfollowed friend even after the derived friendship disappears.
create table if not exists public.feed_unfollows (
 viewer uuid references public.profiles on delete cascade,
 author uuid references public.profiles on delete cascade,
 primary key(viewer,author)
);
alter table public.feed_unfollows enable row level security;
revoke all on public.feed_unfollows from public,anon,authenticated;
grant select on public.feed_unfollows to authenticated;
drop policy if exists "my feed exclusions" on public.feed_unfollows;
create policy "my feed exclusions" on public.feed_unfollows for select to authenticated using (viewer=public.me());
insert into public.feed_unfollows(viewer,author)
select v,a from public.friendships f cross join lateral (values(f.requester,f.addressee),(f.addressee,f.requester)) pair(v,a)
where f.status='accepted' and not exists(select from public.follows where follower=v and followee=a and status='accepted')
on conflict do nothing;
delete from public.friendships f where f.status <> 'accepted'
  or not exists (select from public.follows x where x.follower=f.requester and x.followee=f.addressee and x.status='accepted')
  or not exists (select from public.follows y where y.followee=f.requester and y.follower=f.addressee and y.status='accepted')
  or exists(select from public.profiles where id in (f.requester,f.addressee) and (is_bot or is_page))
  or public.blocked_either(f.requester,f.addressee);
insert into public.friendships(requester,addressee,status)
 select x.follower,x.followee,'accepted' from public.follows x join public.follows y
 on y.follower=x.followee and y.followee=x.follower
 where x.follower<x.followee and x.status='accepted' and y.status='accepted'
   and not public.blocked_either(x.follower,x.followee)
   and not exists(select from public.profiles where id in (x.follower,x.followee) and (is_bot or is_page))
 on conflict do nothing;

create or replace function public.sync_mutual_follows()
returns trigger language plpgsql security definer set search_path=public as $$
declare a uuid; b uuid;
begin
 if tg_op='DELETE' then a:=old.follower; b:=old.followee;
 else a:=new.follower; b:=new.followee; end if;
 perform pg_advisory_xact_lock(hashtextextended(least(a,b)::text||greatest(a,b)::text,0));
 if tg_op='DELETE' then
   if old.status='accepted' and a=public.me() and exists(select from public.profiles where id=a) and exists(select from public.profiles where id=b) then
     insert into public.feed_unfollows values(a,b) on conflict do nothing;
   end if;
 elsif new.status='accepted' then
   delete from public.feed_unfollows where viewer=a and author=b;
 end if;
 if tg_op<>'DELETE' and new.status='accepted'
   and exists(select from public.follows where follower=b and followee=a and status='accepted')
   and not public.blocked_either(a,b)
   and not exists(select from public.profiles where id in (a,b) and (is_page or is_bot)) then
   insert into public.friendships(requester,addressee,status) values(least(a,b),greatest(a,b),'accepted') on conflict do nothing;
 else
   delete from public.friendships where least(requester,addressee)=least(a,b) and greatest(requester,addressee)=greatest(a,b);
 end if;
 return null;
end;
$$;
drop trigger if exists sync_mutual_follows on public.follows;
create trigger sync_mutual_follows after insert or update of status or delete on public.follows
for each row execute function public.sync_mutual_follows();

-- Keep older clients working without ever creating the other person's follow.
create or replace function public.send_friend_request(p_other uuid)
returns text language plpgsql security invoker set search_path=public as $$
declare who uuid:=public.me();
begin
 if who is null or p_other is null or p_other=who or public.is_banned() or public.blocked_either(who,p_other)
    or not exists(select from public.profiles where id=p_other and not is_bot and not is_page)
    or public.is_page(who) then raise exception 'not_allowed'; end if;
 insert into public.follows(follower,followee) values(who,p_other) on conflict do nothing;
 return case when public.are_friends(who,p_other) then 'friends'
   when exists(select from public.follows where follower=who and followee=p_other and status='pending') then 'requested'
   else 'following' end;
end;
$$;
create or replace function public.respond_friend_request(p_other uuid,p_accept boolean)
returns text language sql stable security definer set search_path=public as $$
 select case when public.are_friends(public.me(),p_other) then 'friends' else 'none' end;
$$;
create or replace function public.remove_friend(p_other uuid)
returns text language plpgsql security definer set search_path=public as $$
begin
 delete from public.follows where follower=public.me() and followee=p_other;
 return 'none';
end;
$$;
revoke execute on function public.sync_mutual_follows(),public.send_friend_request(uuid),
 public.respond_friend_request(uuid,boolean),public.remove_friend(uuid) from public,anon;
grant execute on function public.sync_mutual_follows(),public.send_friend_request(uuid),
 public.respond_friend_request(uuid,boolean),public.remove_friend(uuid) to authenticated;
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
             else not exists(select from public.feed_unfollows u where u.viewer=(select id from me) and u.author=po.author_id)
                  and po.created_at > now() - interval '30 days' and po.boost > 0 and a.reach > 0
                  and (po.community_id is null or (select privacy from public.communities c where c.id = po.community_id) = 'public')
           end
  ),
  -- For you only: who wrote it to me, how the post is doing, whether I've seen it.
  interactions as (
    select author_id, sum(weight)::int affinity from (
      select p.author_id, 1 weight from public.likes l join public.posts p on p.id=l.post_id
        where (select yes from ranked_tab) and l.user_id=(select id from me) and l.created_at > now()-interval '60 days'
      union all
      select p.author_id, 2 from public.comments c join public.posts p on p.id=c.post_id
        where (select yes from ranked_tab) and c.author_id=(select id from me) and c.created_at > now()-interval '60 days'
    ) activity group by author_id
  ),
  facts as (
    select b.*,
           case when b.author_id = (select id from me) then 'me'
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
  scored as (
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

commit;
