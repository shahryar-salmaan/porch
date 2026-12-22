-- 082: the friends list (and the friend-request badge, which counts incoming requests from it)
-- worked out "which profile am I" several times for every friendship row. It now does it once.
-- Live, for the busiest person: 34 ms -> 1.8 ms; same rows for all 179 accounts.
-- Safe to run more than once.

create or replace function public.friend_lists()
returns table(relation text, since timestamptz, id uuid, username text, display_name text,
              avatar_url text, verified text, is_bot boolean, bio text)
language sql stable security definer set search_path = public as $$
  with m as materialized (select public.me() as id)
  select case when f.status = 'accepted' then 'friends'
              when f.addressee = m.id then 'incoming' else 'outgoing' end,
         f.created_at, p.id, p.username, p.display_name, p.avatar_url, p.verified, p.is_bot, p.bio
    from m
    join public.friendships f on f.requester = m.id or f.addressee = m.id
    join public.profiles p on p.id = case when f.requester = m.id then f.addressee else f.requester end
   where not exists (select 1 from public.blocks b
                      where (b.blocker = m.id and b.blocked = p.id) or (b.blocker = p.id and b.blocked = m.id))
   order by f.created_at desc;
$$;

revoke execute on function public.friend_lists() from public, anon;
grant execute on function public.friend_lists() to authenticated;
