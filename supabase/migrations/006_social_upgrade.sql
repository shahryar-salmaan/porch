-- 006: a big social upgrade. Safe to run more than once.
--  1. Post privacy: Public, Friends, Friends of friends, Only me, Custom (chosen people).
--     Staff no longer see friends-only posts and stories in their feed (only reported ones),
--     and your other profiles/pages no longer see your friends-only posts.
--  2. Long posts (up to 5000 characters), "Hide from profile", feeling/activity, location.
--  3. Quote reposts (say something about it) and reposting your own posts.
--  4. Reactions on posts (like, love, haha, wow, sad, angry) with a list of who reacted,
--     and reactions on chat messages.
--  5. Tagging friends in posts, with "review tags before they show on my profile".
--  6. Sending a friend request also follows them (you unfollow yourself if you want).
--  7. Staff restrictions: no messages / no comments / no posts, for a time or for good.
--  8. Badges staff can create and give; automatic ones are only Founder, Early member
--     and Bot developer (has an approved bot).
--  9. The "For you" feed is ranked (fresh + popular), includes public groups and pages,
--     and staff can boost or lower a post or a whole profile.
-- 10. Invisible status, no online status for pages, profile reports, mutual connections.

-- ============================================================ 1. post privacy

alter table public.posts drop constraint if exists posts_audience_check;
alter table public.posts add constraint posts_audience_check
  check (audience in ('public', 'friends', 'fof', 'only_me', 'custom'));
alter table public.posts drop constraint if exists posts_body_check;
alter table public.posts add constraint posts_body_check check (char_length(body) <= 5000);
alter table public.posts add column if not exists hidden_from_profile boolean not null default false;
alter table public.posts add column if not exists feeling text;
alter table public.posts add column if not exists location text;
alter table public.posts add column if not exists quote_of bigint references public.posts (id) on delete set null;
alter table public.posts add column if not exists boost real not null default 1;
alter table public.posts drop constraint if exists posts_feeling_len;
alter table public.posts add constraint posts_feeling_len check (char_length(feeling) between 1 and 60);
alter table public.posts drop constraint if exists posts_location_len;
alter table public.posts add constraint posts_location_len check (char_length(location) between 1 and 80);
alter table public.posts drop constraint if exists posts_boost_range;
alter table public.posts add constraint posts_boost_range check (boost between 0 and 5);
-- a quote repost may have no text of its own
alter table public.posts drop constraint if exists posts_check;
alter table public.posts drop constraint if exists posts_has_content;
alter table public.posts add constraint posts_has_content
  check (char_length(trim(body)) > 0 or image_url is not null or quote_of is not null);

alter table public.profiles add column if not exists reach real not null default 1;
alter table public.profiles drop constraint if exists profiles_reach_range;
alter table public.profiles add constraint profiles_reach_range check (reach between 0 and 5);
alter table public.profiles add column if not exists review_tags boolean not null default false;
-- Like Facebook: friends of a tagged person can also see a friends-only post they're tagged in.
alter table public.profiles add column if not exists share_tags boolean not null default true;

-- Chosen people for "Custom" posts. Only the author sees the list.
create table if not exists public.post_audience (
  post_id    bigint not null references public.posts (id) on delete cascade,
  profile_id uuid   not null references public.profiles (id) on delete cascade,
  primary key (post_id, profile_id)
);
alter table public.post_audience enable row level security;
drop policy if exists "author sees custom audience" on public.post_audience;
create policy "author sees custom audience" on public.post_audience for select to authenticated
  using (public.owns(public.post_author(post_id)));
revoke insert, update, delete on public.post_audience from anon, authenticated;

-- Is the viewer a friend of someone tagged in this post who shares their tags with friends?
-- (post_tags is created further down; the body is only checked when it runs.)
create or replace function public.friend_of_tagged(p_viewer uuid, p_post bigint)
returns boolean language plpgsql stable security definer set search_path = public as $$
begin
  return exists (select 1 from public.post_tags t join public.profiles tp on tp.id = t.profile_id
                  where t.post_id = p_post and t.status = 'accepted' and tp.share_tags
                    and public.are_friends(p_viewer, t.profile_id));
end;
$$;
revoke execute on function public.friend_of_tagged(uuid, bigint) from public, anon, authenticated;

-- One place that decides who can see a post.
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
  if v_community is not null then
    return (select privacy from public.communities where id = v_community) = 'public'
        or exists (select 1 from public.community_members where community_id = v_community
                     and profile_id = p_viewer and status = 'member');
  end if;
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

-- The profile in use. Staff who review reports also see a post that was reported.
create or replace function public.can_see_post(p bigint)
returns boolean language sql stable security definer set search_path = public as $$
  select public.can_see_post_as(public.me(), p)
      or (public.has_perm('reports.view') and exists (select 1 from public.reports r where r.post_id = p));
$$;

create or replace function public.profile_can_see_post(p_viewer uuid, p_post bigint)
returns boolean language sql stable security definer set search_path = public as $$
  select public.can_see_post_as(p_viewer, p_post);
$$;

revoke execute on function public.can_see_post_as(uuid, bigint) from public, anon, authenticated;
revoke execute on function public.profile_can_see_post(uuid, bigint) from public, anon, authenticated;
revoke execute on function public.can_see_post(bigint) from public, anon;
grant execute on function public.can_see_post(bigint) to authenticated;

drop policy if exists "posts readable" on public.posts;
create policy "posts readable" on public.posts for select to authenticated
  using (public.can_see_post(id));

-- Writing a post: groups as before; a quote must be of a public post you can see.
drop policy if exists "create own posts" on public.posts;
create policy "create own posts" on public.posts for insert to authenticated
  with check (public.owns(author_id) and not public.is_banned() and not public.owner_banned(author_id)
              and (community_id is null or public.community_role(community_id) is not null)
              and boost = 1
              and (quote_of is null or (public.can_see_post(quote_of)
                   and (select audience = 'public' and community_id is null from public.posts q where q.id = quote_of))));

-- Authors may change who sees a post and whether it shows on their profile.
create or replace function public.set_post_options(p_post bigint, p_audience text default null,
                                                    p_hidden boolean default null, p_people uuid[] default null)
returns void language plpgsql security definer set search_path = public as $$
declare v_author uuid := public.post_author(p_post);
begin
  if v_author is null or not public.owns(v_author) or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_audience is not null then
    if p_audience not in ('public', 'friends', 'fof', 'only_me', 'custom') then raise exception 'bad_audience'; end if;
    update public.posts set audience = p_audience where id = p_post and community_id is null;
  end if;
  if p_hidden is not null then update public.posts set hidden_from_profile = p_hidden where id = p_post; end if;
  if p_people is not null then
    delete from public.post_audience where post_id = p_post;
    insert into public.post_audience (post_id, profile_id)
      select p_post, x from unnest(p_people[1:200]) x
       where x <> v_author and public.are_friends(v_author, x)
      on conflict do nothing;
  end if;
end;
$$;
revoke execute on function public.set_post_options(bigint, text, boolean, uuid[]) from public, anon;
grant execute on function public.set_post_options(bigint, text, boolean, uuid[]) to authenticated;

-- Stories: friends-only means friends of that exact profile. Staff don't get to see them all.
drop policy if exists "see stories you are allowed to" on public.stories;
create policy "see stories you are allowed to" on public.stories for select to authenticated
  using (profile_id = public.me()
         or (expires_at > now() and not public.blocked_either(public.me(), profile_id)
             and (audience = 'everyone' or public.are_friends(public.me(), profile_id))));

-- ============================================================ 3. reposts

drop policy if exists "repost as yourself" on public.reposts;
create policy "repost as yourself" on public.reposts for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned()
              and public.can_see_post(post_id)
              and (select audience = 'public'
                          and (community_id is null or (select privacy from public.communities c where c.id = community_id) = 'public')
                     from public.posts where id = post_id)   -- only public posts can be reposted
              and not public.blocked_either(profile_id, public.post_author(post_id)));

-- ============================================================ 4. reactions

alter table public.likes add column if not exists kind text not null default 'like';
-- (once update 016 allows any emoji, re-running this keeps that wider rule)
do $$ begin
  if not exists (select 1 from pg_constraint where conname = 'likes_reaction_check') then
    alter table public.likes drop constraint if exists likes_kind_check;
    alter table public.likes add constraint likes_kind_check check (kind in ('like', 'love', 'haha', 'wow', 'sad', 'angry'));
  end if;
end $$;
grant update (kind) on public.likes to authenticated;
drop policy if exists "change your reaction" on public.likes;
create policy "change your reaction" on public.likes for update to authenticated
  using (public.owns(user_id)) with check (public.owns(user_id) and not public.is_banned());

-- Who reacted to a post you can see (people you blocked, or who blocked you, are left out).
create or replace function public.post_reactions(p_post bigint)
returns table (profile_id uuid, username text, display_name text, avatar_url text, verified text, kind text, created_at timestamptz)
language sql stable security definer set search_path = public as $$
  select p.id, p.username, p.display_name, p.avatar_url, p.verified, l.kind, l.created_at
    from public.likes l join public.profiles p on p.id = l.user_id
   where l.post_id = p_post and public.can_see_post(p_post)
     and not public.blocked_either(public.me(), p.id)
   order by l.created_at desc
   limit 500;
$$;
revoke execute on function public.post_reactions(bigint) from public, anon;
grant execute on function public.post_reactions(bigint) to authenticated;

create table if not exists public.message_reactions (
  message_id bigint not null references public.messages (id) on delete cascade,
  profile_id uuid   not null references public.profiles (id) on delete cascade,
  emoji      text   not null check (emoji in ('like', 'love', 'haha', 'wow', 'sad', 'angry')),
  created_at timestamptz not null default now(),
  primary key (message_id, profile_id)
);
alter table public.message_reactions enable row level security;
drop policy if exists "see reactions in your chats" on public.message_reactions;
create policy "see reactions in your chats" on public.message_reactions for select to authenticated
  using (public.in_chat(public.message_chat(message_id)));
drop policy if exists "react in your chats" on public.message_reactions;
create policy "react in your chats" on public.message_reactions for insert to authenticated
  with check (profile_id = public.me() and not public.is_banned() and public.in_chat(public.message_chat(message_id)));
drop policy if exists "change your message reaction" on public.message_reactions;
create policy "change your message reaction" on public.message_reactions for update to authenticated
  using (profile_id = public.me()) with check (profile_id = public.me());
drop policy if exists "remove your message reaction" on public.message_reactions;
create policy "remove your message reaction" on public.message_reactions for delete to authenticated
  using (profile_id = public.me());
grant select, insert, delete on public.message_reactions to authenticated;
grant update (emoji) on public.message_reactions to authenticated;
grant select on public.message_reactions to service_role;

-- ============================================================ 5. tags

create table if not exists public.post_tags (
  post_id    bigint not null references public.posts (id) on delete cascade,
  profile_id uuid   not null references public.profiles (id) on delete cascade,
  status     text   not null default 'accepted' check (status in ('pending', 'accepted')),
  created_at timestamptz not null default now(),
  primary key (post_id, profile_id)
);
create index if not exists post_tags_profile_idx on public.post_tags (profile_id);
alter table public.post_tags enable row level security;
drop policy if exists "see tags" on public.post_tags;
create policy "see tags" on public.post_tags for select to authenticated
  using (public.can_see_post(post_id) and (status = 'accepted' or public.owns(profile_id) or public.owns(public.post_author(post_id))));
revoke insert, update, delete on public.post_tags from anon, authenticated;
grant select on public.post_tags to authenticated;

alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin', 'tag', 'tag_request'));

-- The author tags friends. Tags of people who review them wait for their OK.
create or replace function public.tag_people(p_post bigint, p_people uuid[])
returns void language plpgsql security definer set search_path = public as $$
declare
  v_author uuid := public.post_author(p_post);
  v_p uuid;
  v_review boolean;
begin
  if v_author is null or not public.owns(v_author) or public.is_banned() then raise exception 'not_allowed'; end if;
  delete from public.post_tags where post_id = p_post and profile_id <> all (coalesce(p_people, '{}'));
  foreach v_p in array coalesce(p_people[1:30], '{}') loop
    continue when v_p = v_author or not public.are_friends(v_author, v_p) or exists
      (select 1 from public.post_tags where post_id = p_post and profile_id = v_p);
    select review_tags into v_review from public.profiles where id = v_p;
    insert into public.post_tags (post_id, profile_id, status)
      values (p_post, v_p, case when coalesce(v_review, false) then 'pending' else 'accepted' end);
    if public.profile_can_see_post(v_p, p_post) then
      perform public.notify(v_p, v_author, case when coalesce(v_review, false) then 'tag_request' else 'tag' end, p_post);
    end if;
  end loop;
end;
$$;

-- The tagged person: accept (shows on your profile) or remove the tag.
create or replace function public.respond_tag(p_post bigint, p_accept boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if p_accept then
    update public.post_tags set status = 'accepted' where post_id = p_post and profile_id = public.me();
  else
    delete from public.post_tags where post_id = p_post and profile_id = public.me();
  end if;
  delete from public.notifications where user_id = public.me() and post_id = p_post and kind = 'tag_request';
end;
$$;
revoke execute on function public.tag_people(bigint, uuid[]), public.respond_tag(bigint, boolean) from public, anon;
grant execute on function public.tag_people(bigint, uuid[]), public.respond_tag(bigint, boolean) to authenticated;

-- ============================================================ 6. a friend request also follows

create or replace function public.friend_request_follows()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if not (select is_page from public.profiles where id = new.addressee) then
    insert into public.follows (follower, followee) values (new.requester, new.addressee) on conflict do nothing;
  end if;
  return null;
end;
$$;
drop trigger if exists friend_request_follows on public.friendships;
create trigger friend_request_follows after insert on public.friendships
  for each row execute function public.friend_request_follows();

-- ============================================================ 7. restrictions

create or replace function public.role_permissions(p_role text)
returns text[] language sql immutable set search_path = public as $$
  select case p_role
    when 'owner' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'roles.manage_admins', 'verification.review', 'reports.view',
                            'reports.resolve', 'content.remove', 'bots.review', 'audit.view', 'platform.config',
                            'users.restrict', 'content.boost', 'badges.manage']
    when 'admin' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'verification.review', 'reports.view', 'reports.resolve',
                            'content.remove', 'bots.review', 'audit.view', 'users.restrict', 'content.boost', 'badges.manage']
    when 'moderator' then array['stats.view', 'users.view', 'users.suspend', 'roles.view', 'reports.view',
                                'reports.resolve', 'content.remove', 'users.restrict']
    when 'support' then array['stats.view', 'users.view', 'roles.view', 'reports.view']
    else array[]::text[] end;
$$;

create table if not exists public.restrictions (
  profile_id  uuid primary key references public.profiles (id) on delete cascade,
  no_messages boolean not null default false,
  no_comments boolean not null default false,
  no_posts    boolean not null default false,
  until       timestamptz,               -- null = until removed
  reason      text not null default '' check (char_length(reason) <= 300),
  set_by      uuid references public.profiles (id) on delete set null,
  created_at  timestamptz not null default now()
);
alter table public.restrictions enable row level security;
drop policy if exists "see own or as staff" on public.restrictions;
create policy "see own or as staff" on public.restrictions for select to authenticated
  using (public.owns(profile_id) or public.has_perm('users.view'));
revoke insert, update, delete on public.restrictions from anon, authenticated;
grant select on public.restrictions to authenticated;

-- Is this profile (or any profile of the same account) restricted from p_what?
create or replace function public.is_restricted(p uuid, p_what text)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from public.restrictions r
      join public.profile_owners a on a.profile_id = r.profile_id
      join public.profile_owners b on b.owner_id = a.owner_id
     where b.profile_id = p and (r.until is null or r.until > now())
       and case p_what when 'messages' then r.no_messages when 'comments' then r.no_comments else r.no_posts end);
$$;
revoke execute on function public.is_restricted(uuid, text) from public, anon;
grant execute on function public.is_restricted(uuid, text) to authenticated;

create or replace function public.set_restrictions(p_profile uuid, p_messages boolean, p_comments boolean, p_posts boolean,
                                                    p_days int default null, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('users.restrict') then raise exception 'not_allowed'; end if;
  if public.owns(p_profile) then raise exception 'cannot_restrict_self'; end if;
  if public.staff_rank(public.staff_role_of(p_profile)) >= public.staff_rank(public.staff_role()) then raise exception 'not_allowed'; end if;
  if not (p_messages or p_comments or p_posts) then
    delete from public.restrictions where profile_id = p_profile;
  else
    insert into public.restrictions (profile_id, no_messages, no_comments, no_posts, until, reason, set_by)
    values (p_profile, p_messages, p_comments, p_posts,
            case when p_days is null then null else now() + make_interval(days => p_days) end, left(coalesce(p_reason, ''), 300), public.me())
    on conflict (profile_id) do update set no_messages = excluded.no_messages, no_comments = excluded.no_comments,
      no_posts = excluded.no_posts, until = excluded.until, reason = excluded.reason, set_by = excluded.set_by, created_at = now();
  end if;
  perform public.audit('user.restrict', p_profile,
    jsonb_build_object('messages', p_messages, 'comments', p_comments, 'posts', p_posts, 'days', p_days, 'reason', p_reason));
end;
$$;

-- The staff role of the account that owns a profile (for "can't restrict someone above you").
create or replace function public.staff_role_of(p uuid)
returns text language sql stable security definer set search_path = public as $$
  select s.role from public.staff_roles s join public.profile_owners o on o.owner_id = s.owner_id where o.profile_id = p limit 1;
$$;
revoke execute on function public.staff_role_of(uuid) from public, anon, authenticated;
revoke execute on function public.set_restrictions(uuid, boolean, boolean, boolean, int, text) from public, anon;
grant execute on function public.set_restrictions(uuid, boolean, boolean, boolean, int, text) to authenticated;

drop policy if exists "restricted: no posts" on public.posts;
create policy "restricted: no posts" on public.posts as restrictive for insert to authenticated
  with check (not public.is_restricted(author_id, 'posts'));
drop policy if exists "restricted: no comments" on public.comments;
create policy "restricted: no comments" on public.comments as restrictive for insert to authenticated
  with check (not public.is_restricted(author_id, 'comments'));
drop policy if exists "restricted: no messages" on public.messages;
create policy "restricted: no messages" on public.messages as restrictive for insert to authenticated
  with check (not public.is_restricted(sender_id, 'messages'));
drop policy if exists "restricted: no reposts" on public.reposts;
create policy "restricted: no reposts" on public.reposts as restrictive for insert to authenticated
  with check (not public.is_restricted(profile_id, 'posts'));

-- ============================================================ 8. badges

create table if not exists public.badges (
  key         text primary key check (key ~ '^[a-z][a-z0-9_]{1,30}$'),
  name        text not null check (char_length(name) between 1 and 40),
  description text not null default '' check (char_length(description) <= 160),
  icon        text not null default 'star' check (icon ~ '^[a-zA-Z]{2,20}$'),
  automatic   boolean not null default false,
  created_at  timestamptz not null default now()
);
insert into public.badges (key, name, description, icon, automatic) values
  ('founder', 'Founder', 'Started Porch', 'crown', true),
  ('early_member', 'Early member', 'One of the first 100 people on Porch', 'sprout', true),
  ('bot_developer', 'Bot developer', 'Runs an approved bot', 'bot', true)
on conflict (key) do nothing;
alter table public.badges enable row level security;
drop policy if exists "badges readable" on public.badges;
create policy "badges readable" on public.badges for select to authenticated using (true);
revoke insert, update, delete on public.badges from anon, authenticated;
grant select on public.badges to authenticated;

create table if not exists public.badge_awards (
  profile_id uuid not null references public.profiles (id) on delete cascade,
  badge_key  text not null references public.badges (key) on delete cascade,
  given_by   uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now(),
  primary key (profile_id, badge_key)
);
alter table public.badge_awards enable row level security;
revoke all on public.badge_awards from anon, authenticated;

-- Staff: create or change a badge (automatic ones can't be changed).
create or replace function public.save_badge(p_key text, p_name text, p_description text, p_icon text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('badges.manage') then raise exception 'not_allowed'; end if;
  if exists (select 1 from public.badges where key = p_key and automatic) then raise exception 'automatic_badge'; end if;
  insert into public.badges (key, name, description, icon) values (lower(p_key), trim(p_name), trim(coalesce(p_description, '')), coalesce(p_icon, 'star'))
  on conflict (key) do update set name = excluded.name, description = excluded.description, icon = excluded.icon;
  perform public.audit('badge.save', null, jsonb_build_object('key', p_key, 'name', p_name));
end;
$$;

create or replace function public.delete_badge(p_key text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('badges.manage') then raise exception 'not_allowed'; end if;
  delete from public.badges where key = p_key and not automatic;
  perform public.audit('badge.delete', null, jsonb_build_object('key', p_key));
end;
$$;

create or replace function public.give_badge(p_profile uuid, p_key text, p_give boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('badges.manage') then raise exception 'not_allowed'; end if;
  if exists (select 1 from public.badges where key = p_key and automatic) then raise exception 'automatic_badge'; end if;
  if p_give then
    insert into public.badge_awards (profile_id, badge_key, given_by) values (p_profile, p_key, public.me()) on conflict do nothing;
  else
    delete from public.badge_awards where profile_id = p_profile and badge_key = p_key;
  end if;
  perform public.audit(case when p_give then 'badge.give' else 'badge.take' end, p_profile, jsonb_build_object('key', p_key));
end;
$$;
revoke execute on function public.save_badge(text, text, text, text), public.delete_badge(text),
  public.give_badge(uuid, text, boolean) from public, anon;
grant execute on function public.save_badge(text, text, text, text), public.delete_badge(text),
  public.give_badge(uuid, text, boolean) to authenticated;

-- Badges are worked out here, so nobody can fake them. No more automatic
-- "Photographer"-style badges for a single photo.
create or replace view public.profile_badges as
select
  p.id,
  array_remove(array[
    case when p.is_founder then 'founder' end,
    case when r.join_rank <= 100 then 'early_member' end,   -- main profiles only
    case when o.is_main and exists (select 1 from public.bots b where b.owner_id = o.owner_id
                                     and (b.can_post = 'yes' or b.can_read = 'yes')) then 'bot_developer' end
  ], null) || coalesce((select array_agg(a.badge_key order by a.created_at) from public.badge_awards a where a.profile_id = p.id), '{}') as badges
from public.profiles p
left join public.profile_owners o on o.profile_id = p.id
left join (select pr.id, row_number() over (order by pr.created_at) as join_rank
             from public.profiles pr
             join public.profile_owners po on po.profile_id = pr.id and po.is_main) r on r.id = p.id;
revoke all on public.profile_badges from anon;
grant select on public.profile_badges to authenticated;

-- ============================================================ 9. feed ranking and boosts

create or replace function public.set_post_boost(p_post bigint, p_boost real)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('content.boost') then raise exception 'not_allowed'; end if;
  update public.posts set boost = greatest(0, least(5, p_boost)) where id = p_post;
  perform public.audit('post.boost', public.post_author(p_post), jsonb_build_object('post', p_post, 'boost', p_boost));
end;
$$;

create or replace function public.set_profile_reach(p_profile uuid, p_reach real)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('content.boost') then raise exception 'not_allowed'; end if;
  update public.profiles set reach = greatest(0, least(5, p_reach)) where id = p_profile;
  perform public.audit('profile.reach', p_profile, jsonb_build_object('reach', p_reach));
end;
$$;
revoke execute on function public.set_post_boost(bigint, real), public.set_profile_reach(uuid, real) from public, anon;
grant execute on function public.set_post_boost(bigint, real), public.set_profile_reach(uuid, real) to authenticated;

drop function if exists public.feed_posts(text, timestamptz, int, uuid, uuid, bigint);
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
                  and (po.author_id = (select id from me) or public.are_friends((select id from me), po.author_id))
             when p_tab = 'following' then po.community_id is null
                  and (po.author_id = (select id from me)
                       or public.are_friends((select id from me), po.author_id)
                       or exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = po.author_id))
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

-- ============================================================ 10. presence, reports, mutuals

alter table public.presence drop constraint if exists presence_state_check;
alter table public.presence add constraint presence_state_check check (state in ('online', 'away', 'dnd', 'playing', 'invisible'));
-- Invisible shows as offline to everyone else. Pages have no online status.
drop policy if exists "see allowed status" on public.presence;
create policy "see allowed status" on public.presence for select to authenticated
  using (public.can_see_status(user_id) and (state <> 'invisible' or public.owns(user_id))
         and not coalesce((select is_page from public.profiles where id = user_id), false));

alter table public.reports add column if not exists profile_id uuid references public.profiles (id) on delete set null;
create or replace function public.reports_before_insert()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if num_nonnulls(new.post_id, new.message_id, new.comment_id, new.profile_id) <> 1 then
    raise exception 'report one post, comment, message or profile';
  end if;
  if new.post_id is not null then
    select body, image_url, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.posts where id = new.post_id;
  elsif new.comment_id is not null then
    select body, null, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.comments where id = new.comment_id;
  elsif new.message_id is not null then
    select body, image_url, sender_id into new.reported_body, new.reported_image, new.reported_author
      from public.messages where id = new.message_id;
  else
    select display_name || ' (@' || username || ')' || coalesce(': ' || nullif(bio, ''), ''), avatar_url, id
      into new.reported_body, new.reported_image, new.reported_author
      from public.profiles where id = new.profile_id;
  end if;
  new.resolved := false;
  new.resolved_by := null;
  new.resolved_at := null;
  new.resolution := null;
  return new;
end;
$$;

-- People you're friends with or follow who are also connected to this profile.
create or replace function public.mutual_connections(p_profile uuid)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_page boolean, relation text)
language sql stable security definer set search_path = public as $$
  with me as (select public.me() as id)
  select x.id, x.username, x.display_name, x.avatar_url, x.verified, x.is_page,
         case when public.are_friends(x.id, p_profile) then 'friends' else 'follows' end
    from public.profiles x
   where x.id <> p_profile and x.id <> (select id from me)
     and (public.are_friends((select id from me), x.id)
          or exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = x.id))
     and (public.are_friends(x.id, p_profile)
          or exists (select 1 from public.follows f where f.follower = x.id and f.followee = p_profile))
     and not public.blocked_either((select id from me), x.id)
   order by public.are_friends((select id from me), x.id) desc, x.display_name
   limit 1000;
$$;
revoke execute on function public.mutual_connections(uuid) from public, anon;
grant execute on function public.mutual_connections(uuid) to authenticated;

-- Live updates for reactions and tags.
do $$
declare t text;
begin
  foreach t in array array['message_reactions', 'post_tags'] loop
    if not exists (select 1 from pg_publication_tables
                    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t) then
      execute format('alter publication supabase_realtime add table public.%I', t);
    end if;
  end loop;
end $$;

-- ============================================================ 11. status choices and tag review setting

-- New status choices: Idle (shows as away) and Invisible (shows as offline).
alter table public.profiles drop constraint if exists profiles_status_check;
alter table public.profiles add constraint profiles_status_check
  check (status in ('auto', 'dnd', 'playing', 'away', 'invisible'));

-- Online status is only ever shown to friends ("everyone" now means friends).
create or replace function public.can_see_status(p uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select public.owns(p) or (
    not public.blocked_either(public.me(), p)
    and (select status_visibility from public.profiles where id = p) in ('everyone', 'friends')
    and public.are_friends(public.me(), p)
  );
$$;
revoke execute on function public.can_see_status(uuid) from public, anon;
grant execute on function public.can_see_status(uuid) to authenticated;

-- People may switch "review tags first" on and off themselves.
grant update (review_tags, share_tags) on public.profiles to authenticated;
