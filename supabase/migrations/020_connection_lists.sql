-- 020: Friends, Followers and Following lists on every profile, with privacy settings.
-- Safe to run more than once.
--
-- Two new settings on a profile (Settings > Privacy):
--   friends_list_visibility  who can see your friends list
--   follows_list_visibility  who can see your followers and the people you follow
-- Each is 'everyone', 'friends' or 'only_me'. A private profile's lists stay hidden from
-- people who can't see the profile, whatever the setting, and blocked people never see them.
-- A connection between two people is shown only when BOTH allow it, so hiding your
-- "following" list also keeps you off the followers lists of the people you follow.

alter table public.profiles add column if not exists friends_list_visibility text not null default 'everyone';
alter table public.profiles add column if not exists follows_list_visibility text not null default 'everyone';
alter table public.profiles drop constraint if exists profiles_friends_list_visibility_check;
alter table public.profiles add constraint profiles_friends_list_visibility_check
  check (friends_list_visibility in ('everyone', 'friends', 'only_me'));
alter table public.profiles drop constraint if exists profiles_follows_list_visibility_check;
alter table public.profiles add constraint profiles_follows_list_visibility_check
  check (follows_list_visibility in ('everyone', 'friends', 'only_me'));
grant update (friends_list_visibility, follows_list_visibility) on public.profiles to authenticated;

-- May p_viewer see p_owner's 'friends' or 'follows' list?
create or replace function public.can_see_list(p_viewer uuid, p_owner uuid, p_kind text)
returns boolean language sql stable security definer set search_path = public as $$
  select p_viewer is not null and p_owner is not null and (
         p_viewer = p_owner
      or (not public.blocked_either(p_viewer, p_owner)
          and public.can_see_private(p_viewer, p_owner)
          and case (select case when p_kind = 'friends' then friends_list_visibility else follows_list_visibility end
                      from public.profiles where id = p_owner)
                when 'everyone' then true
                when 'friends'  then public.are_friends(p_viewer, p_owner)
                else false end));
$$;
revoke execute on function public.can_see_list(uuid, uuid, text) from public, anon;
grant execute on function public.can_see_list(uuid, uuid, text) to authenticated;

-- Follow rows: your own always; anyone else's only when both people's lists may be seen.
drop policy if exists "see follows" on public.follows;
create policy "see follows" on public.follows for select to authenticated
  using (public.owns(follower) or public.owns(followee)
         or (status = 'accepted'
             and public.can_see_list(public.me(), follower, 'follows')
             and public.can_see_list(public.me(), followee, 'follows')));

-- Someone's friends (friendships themselves stay private to the two people).
create or replace function public.profile_friends(p_profile uuid)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_bot boolean)
language sql stable security definer set search_path = public as $$
  select x.id, x.username, x.display_name, x.avatar_url, x.verified, x.is_bot
    from public.friendships f
    join public.profiles x on x.id = case when f.requester = p_profile then f.addressee else f.requester end
   where f.status = 'accepted'
     and (f.requester = p_profile or f.addressee = p_profile)
     and public.can_see_list(public.me(), p_profile, 'friends')
     and not public.blocked_either(public.me(), x.id)
     -- the friend's own setting counts too (your own list always shows everyone)
     and (public.owns(p_profile) or x.id = public.me() or public.can_see_list(public.me(), x.id, 'friends'))
   order by f.created_at desc
   limit 5000;
$$;
revoke execute on function public.profile_friends(uuid) from public, anon;
grant execute on function public.profile_friends(uuid) to authenticated;

-- "Friends with … / Followed by …" on a profile follows the same settings.
create or replace function public.mutual_connections(p_profile uuid)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_page boolean, relation text)
language sql stable security definer set search_path = public as $$
  with me as (select public.me() as id)
  select x.id, x.username, x.display_name, x.avatar_url, x.verified, x.is_page,
         case when public.are_friends(x.id, p_profile)
                   and public.can_see_list((select id from me), x.id, 'friends')
                   and public.can_see_list((select id from me), p_profile, 'friends')
              then 'friends' else 'follows' end
    from public.profiles x
   where x.id <> p_profile and x.id <> (select id from me)
     and public.can_see_private((select id from me), p_profile)
     and (public.are_friends((select id from me), x.id)
          or exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = x.id and f.status = 'accepted'))
     and ((public.are_friends(x.id, p_profile)
           and public.can_see_list((select id from me), x.id, 'friends')
           and public.can_see_list((select id from me), p_profile, 'friends'))
          or (exists (select 1 from public.follows f where f.follower = x.id and f.followee = p_profile and f.status = 'accepted')
              and public.can_see_list((select id from me), x.id, 'follows')
              and public.can_see_list((select id from me), p_profile, 'follows')))
     and not public.blocked_either((select id from me), x.id)
   order by public.are_friends((select id from me), x.id) desc, x.display_name
   limit 1000;
$$;
revoke execute on function public.mutual_connections(uuid) from public, anon;
grant execute on function public.mutual_connections(uuid) to authenticated;
