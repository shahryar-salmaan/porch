-- 012: private profiles and follow requests.
-- Safe to run more than once.
--
-- A private profile shows strangers only its name, @username, photo, bio and counts.
-- Its posts, stories, About details and follow lists are for friends and approved
-- followers. Following a private profile sends a request it can accept or decline.
-- Pages and bots can't be private (they exist to be found).
-- Everything is enforced here in the database, so no app can get around it.

alter table public.profiles add column if not exists is_private boolean not null default false;
alter table public.profiles drop constraint if exists profiles_private_people_only;
alter table public.profiles add constraint profiles_private_people_only
  check (not (is_private and (is_page or is_bot)));
grant update (is_private) on public.profiles to authenticated;

alter table public.follows add column if not exists status text not null default 'accepted';
alter table public.follows drop constraint if exists follows_status_check;
alter table public.follows add constraint follows_status_check check (status in ('pending', 'accepted'));

alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin', 'tag', 'tag_request',
                  'broadcast', 'follow_request', 'follow_accept'));

-- ------------------------------------------------------------------ who may see a private profile

-- True when the viewer may see this profile's posts, stories, details and lists:
-- it isn't private, or it's the viewer's own, or they are friends, or an approved follower.
create or replace function public.can_see_private(p_viewer uuid, p_owner uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select p_viewer is not null and (
         p_viewer = p_owner
      or not coalesce((select is_private from public.profiles where id = p_owner), false)
      or public.are_friends(p_viewer, p_owner)
      or exists (select 1 from public.follows f
                  where f.follower = p_viewer and f.followee = p_owner and f.status = 'accepted'));
$$;
revoke execute on function public.can_see_private(uuid, uuid) from public, anon;
grant execute on function public.can_see_private(uuid, uuid) to authenticated;

-- Posts: same rules as before (from 006), plus the private-profile check.
create or replace function public.can_see_post_as(p_viewer uuid, p_post bigint)
returns boolean language plpgsql stable security definer set search_path = public as $$
declare
  v_author uuid; v_audience text; v_community uuid;
begin
  select author_id, audience, community_id into v_author, v_audience, v_community from public.posts where id = p_post;
  if v_author is null or p_viewer is null then return false; end if;
  if v_author = p_viewer then return true; end if;
  if public.blocked_either(p_viewer, v_author) then return false; end if;
  -- people tagged in a post can always see it (unless it's "only me")
  if v_audience <> 'only_me' and exists (select 1 from public.post_tags where post_id = p_post and profile_id = p_viewer) then
    return true;
  end if;
  -- posts in a group follow the group's rules
  if v_community is not null then
    return (select privacy from public.communities where id = v_community) = 'public'
        or exists (select 1 from public.community_members where community_id = v_community
                     and profile_id = p_viewer and status = 'member');
  end if;
  -- a private profile's own posts: friends and approved followers only
  if not public.can_see_private(p_viewer, v_author) then return false; end if;
  return case v_audience
    when 'public'  then true
    when 'friends' then public.are_friends(p_viewer, v_author) or public.friend_of_tagged(p_viewer, p_post)
    when 'fof'     then public.are_friends(p_viewer, v_author) or public.friend_of_tagged(p_viewer, p_post) or exists (
                          select 1 from public.friendships a
                          join public.friendships b on b.status = 'accepted'
                           and (case when b.requester = v_author then b.addressee else b.requester end)
                             = (case when a.requester = p_viewer then a.addressee else a.requester end)
                           and v_author in (b.requester, b.addressee)
                          where a.status = 'accepted' and p_viewer in (a.requester, a.addressee))
    when 'custom'  then exists (select 1 from public.post_audience where post_id = p_post and profile_id = p_viewer)
    else false   -- only_me
  end;
end;
$$;
revoke execute on function public.can_see_post_as(uuid, bigint) from public, anon, authenticated;

-- Stories
drop policy if exists "see stories you are allowed to" on public.stories;
create policy "see stories you are allowed to" on public.stories for select to authenticated
  using (profile_id = public.me()
         or (expires_at > now() and not public.blocked_either(public.me(), profile_id)
             and public.can_see_private(public.me(), profile_id)
             and (audience = 'everyone' or public.are_friends(public.me(), profile_id))));

-- About details (city, work, school...)
drop policy if exists "see allowed details" on public.profile_details;
create policy "see allowed details" on public.profile_details for select to authenticated
  using (public.owns(profile_id) or public.is_admin()
         or (not public.blocked_either(public.me(), profile_id)
             and public.can_see_private(public.me(), profile_id)
             and case visibility when 'everyone' then true
                                 when 'friends' then public.are_friends(public.me(), profile_id)
                                 else false end));

-- Follow lists: your own follows always; a private profile's lists only for those allowed.
drop policy if exists "see follows" on public.follows;
create policy "see follows" on public.follows for select to authenticated
  using (public.owns(follower) or public.owns(followee)
         or (status = 'accepted'
             and not public.blocked_either(public.me(), follower) and not public.blocked_either(public.me(), followee)
             and public.can_see_private(public.me(), follower) and public.can_see_private(public.me(), followee)));

-- ------------------------------------------------------------------ follow requests

-- A new follow of a private profile starts as a request (whatever the app sends).
create or replace function public.follow_set_status()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if coalesce((select is_private from public.profiles where id = new.followee), false)
     and not public.are_friends(new.follower, new.followee) then
    new.status := 'pending';
  else
    new.status := 'accepted';
  end if;
  return new;
end;
$$;
drop trigger if exists follow_set_status on public.follows;
create trigger follow_set_status before insert on public.follows
  for each row execute function public.follow_set_status();

-- Tell the person: a new follower, or a follow request.
create or replace function public.on_follow()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.status = 'pending' then
    perform public.notify(new.followee, new.follower, 'follow_request', null);
  elsif not public.are_friends(new.follower, new.followee) then
    perform public.notify(new.followee, new.follower, 'follow', null);
  end if;
  return new;
end;
$$;

-- Accept or decline a request to follow one of your profiles.
create or replace function public.respond_follow_request(p_profile uuid, p_follower uuid, p_accept boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.owns(p_profile) then raise exception 'not_allowed'; end if;
  if p_accept then
    update public.follows set status = 'accepted'
     where follower = p_follower and followee = p_profile and status = 'pending';
    if found then perform public.notify(p_follower, p_profile, 'follow_accept', null); end if;
  else
    delete from public.follows where follower = p_follower and followee = p_profile and status = 'pending';
  end if;
  delete from public.notifications
   where user_id = p_profile and actor_id = p_follower and kind = 'follow_request';
end;
$$;

-- Requests waiting for one of your profiles.
create or replace function public.follow_requests(p_profile uuid)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, requested_at timestamptz)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.owns(p_profile) then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, p.verified, f.created_at
      from public.follows f join public.profiles p on p.id = f.follower
     where f.followee = p_profile and f.status = 'pending'
     order by f.created_at desc;
end;
$$;

-- Turning private off lets everyone waiting in.
create or replace function public.accept_requests_when_public()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.is_private and not new.is_private then
    update public.follows set status = 'accepted' where followee = new.id and status = 'pending';
    delete from public.notifications where user_id = new.id and kind = 'follow_request';
  end if;
  return new;
end;
$$;
drop trigger if exists accept_requests_when_public on public.profiles;
create trigger accept_requests_when_public after update of is_private on public.profiles
  for each row execute function public.accept_requests_when_public();

-- Counts: only real followers. 'requested' tells you about your own pending request.
create or replace function public.follow_counts(p uuid)
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'followers', (select count(*) from public.follows where followee = p and status = 'accepted'),
    'following', (select count(*) from public.follows where follower = p and status = 'accepted'),
    'requested', exists (select 1 from public.follows where follower = public.me() and followee = p and status = 'pending'),
    'requests',  case when public.owns(p) then (select count(*) from public.follows where followee = p and status = 'pending') else 0 end);
$$;

-- Becoming friends also lets a waiting follow request in.
create or replace function public.accept_follow_on_friendship()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.status = 'accepted' then
    update public.follows set status = 'accepted'
     where status = 'pending'
       and ((follower = new.requester and followee = new.addressee) or (follower = new.addressee and followee = new.requester));
    delete from public.notifications
     where kind = 'follow_request'
       and ((user_id = new.addressee and actor_id = new.requester) or (user_id = new.requester and actor_id = new.addressee));
  end if;
  return null;
end;
$$;
drop trigger if exists accept_follow_on_friendship on public.friendships;
create trigger accept_follow_on_friendship after insert or update of status on public.friendships
  for each row execute function public.accept_follow_on_friendship();

-- A cancelled request disappears from the other person's notifications.
create or replace function public.follow_request_cancelled()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.status = 'pending' then
    delete from public.notifications where user_id = old.followee and actor_id = old.follower and kind = 'follow_request';
  end if;
  return null;
end;
$$;
drop trigger if exists follow_request_cancelled on public.follows;
create trigger follow_request_cancelled after delete on public.follows
  for each row execute function public.follow_request_cancelled();

-- Mutual connections (from 006): only real follows count, never pending requests.
create or replace function public.mutual_connections(p_profile uuid)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_page boolean, relation text)
language sql stable security definer set search_path = public as $$
  with me as (select public.me() as id)
  select x.id, x.username, x.display_name, x.avatar_url, x.verified, x.is_page,
         case when public.are_friends(x.id, p_profile) then 'friends' else 'follows' end
    from public.profiles x
   where x.id <> p_profile and x.id <> (select id from me)
     and public.can_see_private((select id from me), p_profile)
     and (public.are_friends((select id from me), x.id)
          or exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = x.id and f.status = 'accepted'))
     and (public.are_friends(x.id, p_profile)
          or exists (select 1 from public.follows f where f.follower = x.id and f.followee = p_profile and f.status = 'accepted'))
     and not public.blocked_either((select id from me), x.id)
   order by public.are_friends((select id from me), x.id) desc, x.display_name
   limit 1000;
$$;
revoke execute on function public.mutual_connections(uuid) from public, anon;
grant execute on function public.mutual_connections(uuid) to authenticated;

revoke execute on function public.respond_follow_request(uuid, uuid, boolean), public.follow_requests(uuid) from public, anon;
grant execute on function public.respond_follow_request(uuid, uuid, boolean), public.follow_requests(uuid) to authenticated;
revoke execute on function public.follow_counts(uuid) from public, anon;
grant execute on function public.follow_counts(uuid) to authenticated;
