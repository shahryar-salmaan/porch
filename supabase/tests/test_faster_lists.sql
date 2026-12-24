-- 119: the faster lists must give exactly the answers the slower ones gave, for everybody:
-- 40 made-up people with random friendships, follows, blocks and privacy settings.
\set ON_ERROR_STOP on
begin;
create or replace function test.old_status_visible_ids()
returns setof uuid language sql stable security definer set search_path = public as $$
  with v as (select public.me() as me)
  select o.id from public.my_profile_ids() as o(id)
    join public.profiles pr on pr.id = o.id and not coalesce(pr.is_page, false)
  union
  select pr.id
    from v
    join public.friendships f on f.status = 'accepted' and (f.requester = v.me or f.addressee = v.me)
    join public.profiles pr on pr.id = case when f.requester = v.me then f.addressee else f.requester end
   where pr.status_visibility in ('everyone', 'friends')
     and not coalesce(pr.is_page, false)
     and not exists (select 1 from public.blocks b
                      where (b.blocker = v.me and b.blocked = pr.id) or (b.blocker = pr.id and b.blocked = v.me));
$$;
create or replace function test.old_people_suggestions(p_limit int default 20)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_private boolean,
               reason text, reason_name text, mutual_count int)
language sql stable security definer set search_path = public as $$
  with me as (select public.me() as id),
  my_friends as (
    select case when f.requester = (select id from me) then f.addressee else f.requester end as id
      from public.friendships f
     where f.status = 'accepted' and (select id from me) in (f.requester, f.addressee)),
  my_follows as (
    select f.followee as id from public.follows f where f.follower = (select id from me) and f.status = 'accepted'),
  links as (
    -- friends of friends, through friends whose list you may see
    select case when f.requester = mf.id then f.addressee else f.requester end as cand, mf.id as via, 'fof' as kind
      from my_friends mf
      join public.friendships f on f.status = 'accepted' and mf.id in (f.requester, f.addressee)
     where public.can_see_list((select id from me), mf.id, 'friends')
    union all
    -- people followed by people you follow
    select fo.followee, mf.id, 'fbf'
      from my_follows mf
      join public.follows fo on fo.follower = mf.id and fo.status = 'accepted'
     where public.can_see_list((select id from me), mf.id, 'follows')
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
        or (l.kind = 'fof' and public.can_see_list((select id from me), l.cand, 'friends'))
        or (l.kind = 'fbf' and public.can_see_list((select id from me), l.cand, 'follows'))
     group by l.cand),
  pool as (
    select p.*, s.mutual, s.followed, s.follows_you, s.fof_via, s.fbf_via,
           (select count(*) from public.follows f where f.followee = p.id and f.status = 'accepted') as followers
      from public.profiles p
      left join scored s on s.cand = p.id
     where p.id <> (select id from me)
       and not public.owns(p.id)
       and not p.is_bot and not p.is_page
       and not public.owner_banned(p.id)
       and not public.blocked_either((select id from me), p.id)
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
$$;
create or replace function test.old_trending_tags(p_days int default 7, p_limit int default 10)
returns table (tag text, posts bigint, people bigint)
language sql stable security definer set search_path = public as $$
  select t.tag, count(*) as posts, count(distinct p.author_id) as people
    from public.posts p
    join public.profiles a on a.id = p.author_id
    cross join lateral unnest(p.tags) as t(tag)
   where p.created_at > now() - make_interval(days => least(greatest(coalesce(p_days, 7), 1), 30))
     and p.audience = 'public' and p.community_id is null
     and not a.is_private and not a.is_bot
     and not public.owner_banned(p.author_id)
     and not public.blocked_either(public.me(), p.author_id)
   group by t.tag
  having count(distinct p.author_id) >= 2
   order by count(distinct p.author_id) desc, count(*) desc, t.tag
   limit least(greatest(coalesce(p_limit, 10), 1), 30);
$$;
insert into auth.users (email, raw_user_meta_data)
  select 'fl_' || i || '@test', jsonb_build_object('username', 'flp' || i, 'display_name', 'Person ' || i) from generate_series(1, 40) i;
select setseed(0.42);
set local session_replication_role = replica;   -- made-up rows, no notices
create temp table p on commit drop as select id, (row_number() over (order by username))::int as n from public.profiles where username like 'flp%';
update public.profiles x set is_private = random() < 0.3,
       friends_list_visibility = (array['everyone', 'friends', 'only_me'])[1 + floor(random() * 3)::int],
       follows_list_visibility = (array['everyone', 'friends', 'only_me'])[1 + floor(random() * 3)::int],
       status_visibility = (array['everyone', 'friends', 'nobody'])[1 + floor(random() * 3)::int],
       -- different days, so the order never depends on a tie
       created_at = now() - (interval '1 day' * p.n) from p where p.id = x.id;
-- (124) the older test people too: some were made in the same instant
update public.profiles x set created_at = now() - interval '100 days' - q.n * interval '1 hour'
  from (select id, row_number() over (order by username) n from public.profiles where username not like 'flp%') q where q.id = x.id;
insert into public.friendships (requester, addressee, status)
  select a.id, b.id, case when random() < 0.8 then 'accepted' else 'pending' end from p a join p b on a.n < b.n where random() < 0.12;
insert into public.follows (follower, followee, status)
  select a.id, b.id, case when random() < 0.85 then 'accepted' else 'pending' end from p a join p b on a.n <> b.n where random() < 0.12;
insert into public.blocks (blocker, blocked) select a.id, b.id from p a join p b on a.n <> b.n where random() < 0.03;
insert into public.posts (author_id, body, audience)
  select id, 'Today #' || (array['tea', 'rain', 'dhaka'])[1 + n % 3], case when n % 7 = 0 then 'friends' else 'public' end from p;
insert into public.posts (author_id, body) select id, 'no tags' from p;
set local session_replication_role = origin;

do $$
declare u record; bad int := 0; found_n int := 0; tags int := 0; seen int := 0;
begin
  for u in select o.owner_id, p.n from p join public.profile_owners o on o.profile_id = p.id loop
    perform set_config('request.jwt.claim.sub', u.owner_id::text, true);
    perform set_config('request.jwt.claims', json_build_object('sub', u.owner_id)::text, true);
    -- (which of several shared friends is named was never fixed, so the name is left out)
    if (select array_agg((id, reason, mutual_count)::text order by o) from public.people_suggestions(50) with ordinality x(id, a, b, c, d, e, reason, g, mutual_count, o))
       is distinct from
       (select array_agg((id, reason, mutual_count)::text order by o) from test.old_people_suggestions(50) with ordinality x(id, a, b, c, d, e, reason, g, mutual_count, o))
    then bad := bad + 1; end if;
    if (select array_agg(x::text order by x::text) from public.status_visible_ids() x) is distinct from
       (select array_agg(x::text order by x::text) from test.old_status_visible_ids() x) then bad := bad + 1; end if;
    if (select array_agg(x::text) from public.trending_tags(7, 10) x) is distinct from
       (select array_agg(x::text) from test.old_trending_tags(7, 10) x) then bad := bad + 1; end if;
    found_n := found_n + (select count(*) from public.people_suggestions(50) where reason in ('mutual', 'followed_by'));
    tags := tags + (select count(*) from public.trending_tags(7, 10));
    seen := seen + (select count(*) from public.status_visible_ids());
  end loop;
  perform test.ok(bad = 0, 'the faster lists answer the same as before for everybody (' || bad || ' differences)');
  perform test.ok(found_n > 40 and tags > 40 and seen > 60, 'and there was something to compare: ' || found_n || ', ' || tags || ', ' || seen);
end $$;
rollback;
