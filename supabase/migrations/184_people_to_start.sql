-- 184: people to follow for somebody new.
--
-- "People you may know" shows a new person mostly other new people, who often never post: the feed stays empty.
-- people_to_start() gives who they know first (follows them, friends of friends), then people who really post:
-- everyone may see their profile, they have a picture, and wrote for everyone at least twice in three weeks, the last
-- time within a week. The order is another one for each new person, so not everybody follows the same few.
-- Only what anyone with an account sees anyway. Same columns as people_suggestions. Safe to run more than once.
begin;
create or replace function public.people_to_start(p_limit int default 12)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_private boolean, reason text, reason_name text, mutual_count int)
language sql stable security definer set search_path = '' as $$
  with viewer as materialized (select public.me() as id),
  known as materialized (
    select s.*, row_number() over () as n from public.people_suggestions(30) s where s.reason in ('follows_you', 'mutual', 'followed_by')),
  busy as materialized (
    select x.author_id as id from public.posts x
     where x.created_at > now() - interval '21 days' and x.audience = 'public' and x.community_id is null and not x.hidden_from_profile
     group by x.author_id having count(*) >= 2 and max(x.created_at) > now() - interval '7 days'),
  active as (
    select p.id, p.username, p.display_name, p.avatar_url, p.verified, p.is_private, 'posts'::text, null::text, 0
      from busy join public.profiles p on p.id = busy.id, viewer v
     where v.id is not null and p.avatar_url is not null and not coalesce(p.is_private, false) and not p.is_bot and not p.is_page and p.reach > 0
       and p.id not in (select public.my_profile_ids()) and not public.owner_banned(p.id)
       and p.id not in (select k.id from known k)
       and not exists (select from public.blocks b where (b.blocker = v.id and b.blocked = p.id) or (b.blocker = p.id and b.blocked = v.id))
       and not exists (select from public.follows f where f.follower = v.id and f.followee = p.id)
       and not exists (select from public.friendships f where (f.requester = v.id and f.addressee = p.id) or (f.addressee = v.id and f.requester = p.id))
       and not exists (select from public.suggestion_hides h where h.profile_id = v.id and h.hidden = p.id))
  select r.id, r.username, r.display_name, r.avatar_url, r.verified, r.is_private, r.reason, r.reason_name, r.mutual_count
    from (select k.id, k.username, k.display_name, k.avatar_url, k.verified, k.is_private, k.reason, k.reason_name, k.mutual_count, k.n as place, '' as mix from known k where k.n <= 6
          union all select a.*, 1000, md5(a.id::text || v.id::text) from active a, viewer v) r
   order by r.place, r.mix limit least(greatest(coalesce(p_limit, 12), 1), 30)
$$;
revoke all on function public.people_to_start(int) from public, anon;
grant execute on function public.people_to_start(int) to authenticated;
notify pgrst, 'reload schema';
commit;
