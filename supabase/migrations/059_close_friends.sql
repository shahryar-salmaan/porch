-- 059: close friends for stories.
-- Each profile keeps its own Close friends list. A story shared with "Close friends"
-- is seen only by the people on that list. The list is private: only its owner can read
-- or change it (people on it can tell only by seeing a close-friends story, as on Instagram).
-- Safe to run more than once.

create table if not exists public.close_friends (
  owner_id   uuid not null references public.profiles(id) on delete cascade,
  friend_id  uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (owner_id, friend_id),
  check (owner_id <> friend_id)
);
create index if not exists close_friends_friend on public.close_friends(friend_id);
alter table public.close_friends enable row level security;

drop policy if exists "see your close friends" on public.close_friends;
create policy "see your close friends" on public.close_friends for select to authenticated
  using (public.owns(owner_id));
-- Only friends or people who follow you can be added.
drop policy if exists "add close friends" on public.close_friends;
create policy "add close friends" on public.close_friends for insert to authenticated
  with check (public.owns(owner_id) and not public.is_banned()
              and (public.are_friends(owner_id, friend_id)
                   or exists (select 1 from public.follows f
                               where f.follower = friend_id and f.followee = owner_id and f.status = 'accepted')));
drop policy if exists "remove close friends" on public.close_friends;
create policy "remove close friends" on public.close_friends for delete to authenticated
  using (public.owns(owner_id));
revoke update on public.close_friends from anon, authenticated;
grant select, insert, delete on public.close_friends to authenticated;

-- Is p_viewer on p_owner's Close friends list? It answers only about yourself (one of the two
-- must be a profile you own), so nobody can probe other people's lists.
create or replace function public.is_close_friend(p_owner uuid, p_viewer uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select (public.owns(p_viewer) or public.owns(p_owner))
     and exists (select 1 from public.close_friends where owner_id = p_owner and friend_id = p_viewer);
$$;
revoke execute on function public.is_close_friend(uuid, uuid) from public, anon;
grant execute on function public.is_close_friend(uuid, uuid) to authenticated;

-- Stories may now be shared with close friends.
alter table public.stories drop constraint if exists stories_audience_check;
alter table public.stories add constraint stories_audience_check
  check (audience in ('friends', 'everyone', 'close_friends'));

-- Who can see a story (same as update 012, plus close friends).
drop policy if exists "see stories you are allowed to" on public.stories;
create policy "see stories you are allowed to" on public.stories for select to authenticated
  using (profile_id = public.me()
         or (expires_at > now() and not public.blocked_either(public.me(), profile_id)
             and public.can_see_private(public.me(), profile_id)
             and case audience
                   when 'everyone' then true
                   when 'close_friends' then public.is_close_friend(profile_id, public.me())
                   else public.are_friends(public.me(), profile_id)
                 end));

-- Replying to a story: the same rule (same as update 025, plus close friends).
create or replace function public.messages_story_ref()
returns trigger language plpgsql security definer set search_path = public as $$
declare s public.stories;
begin
  new.story_ref := null;
  if new.story_id is null then return new; end if;
  select * into s from public.stories where id = new.story_id;
  if s.id is null or s.profile_id = new.sender_id
     or not exists (select 1 from public.chat_members m where m.chat_id = new.chat_id and m.profile_id = s.profile_id)
     or public.blocked_either(new.sender_id, s.profile_id)
     or not public.can_see_private(new.sender_id, s.profile_id)
     or not (case s.audience
               when 'everyone' then true
               when 'close_friends' then public.is_close_friend(s.profile_id, new.sender_id)
               else public.are_friends(new.sender_id, s.profile_id)
             end) then
    new.story_id := null;
    return new;
  end if;
  new.story_ref := jsonb_build_object('id', s.id, 'owner', s.profile_id, 'image_url', s.image_url,
                                      'text', left(s.text_body, 120), 'bg', s.bg);
  return new;
end;
$$;
revoke execute on function public.messages_story_ref() from public, anon, authenticated;
