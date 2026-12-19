-- 026: people suggestions ("People you may know"). Safe to run more than once.
--
-- Replaces the long "Everyone on Porch" list, which won't work with many people.
-- Who is suggested, best first:
--   * people who follow you (and you don't follow back)
--   * friends of your friends (more friends in common = higher)
--   * people followed by people you follow
--   * a small lift for people with a photo, people who joined in the last 2 weeks
--     (so new people get found while Porch is small), and people many follow
-- Never suggested: you or your other profiles, friends, people you follow or have a
-- request with, people you blocked or who blocked you, banned accounts, bots, pages,
-- and anyone you tapped "Remove" on.
-- Privacy: a connection only counts when you're allowed to see it, so a hidden friends or
-- following list (update 020) is never revealed by a suggestion.

create table if not exists public.suggestion_hides (
  profile_id  uuid not null references public.profiles (id) on delete cascade,   -- who hid it
  hidden      uuid not null references public.profiles (id) on delete cascade,   -- who was hidden
  created_at  timestamptz not null default now(),
  primary key (profile_id, hidden)
);
alter table public.suggestion_hides enable row level security;
drop policy if exists "your own hidden suggestions" on public.suggestion_hides;
create policy "your own hidden suggestions" on public.suggestion_hides for all to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id));
revoke all on public.suggestion_hides from anon, authenticated;
grant select, insert, delete on public.suggestion_hides to authenticated;

create or replace function public.people_suggestions(p_limit int default 20)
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
revoke execute on function public.people_suggestions(int) from public, anon;
grant execute on function public.people_suggestions(int) to authenticated;
