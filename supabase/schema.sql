-- ============================================================
-- Porch database setup
-- Paste this whole file into Supabase > SQL Editor > New query,
-- then press Run. Run it once, on a new empty project.
-- ============================================================


-- ------------------------------------------------------------
-- 1. Tables
-- ------------------------------------------------------------

-- Usernames: 3 to 20 characters, lowercase English letters, numbers, dots,
-- dashes and underscores. They start and end with a letter or number and
-- never have two of . - _ in a row (so "shahryar.salmaan" works,
-- ".ali", "ali." and "ali..x" don't).
create function public.valid_username(u text)
returns boolean language sql immutable set search_path = public as $$
  select coalesce(u ~ '^[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]$' and u !~ '[._-]{2}', false);
$$;

-- Invite codes: people need one to sign up while Porch is in testing.
create table public.invite_codes (
  code        text primary key,
  uses_left   int  not null default 10 check (uses_left >= 0),
  created_at  timestamptz not null default now()
);

-- Profiles. Each account has one main profile and up to 3 alternative
-- profiles. Which account owns a profile is kept in profile_owners, which
-- only the owner and admins can read, so nobody else can link them.
create table public.profiles (
  id            uuid primary key default gen_random_uuid(),
  username      text not null unique check (public.valid_username(username)),
  display_name  text not null check (char_length(display_name) between 1 and 40),
  bio           text not null default '' check (char_length(bio) <= 160),
  avatar_url    text check (avatar_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/photos/'),
  cover_url     text check (cover_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/photos/'),
  follow_privacy text not null default 'everyone' check (follow_privacy in ('everyone', 'friends')),
  -- status the person chose: 'auto' = Online/Away/Offline worked out by the app,
  -- 'dnd' = Do not disturb, 'playing' = Playing
  status        text not null default 'auto' check (status in ('auto', 'dnd', 'playing')),
  activity      text not null default '' check (char_length(activity) <= 60),
  -- privacy choices, set by each person in Settings
  status_visibility  text not null default 'friends'
                     check (status_visibility in ('everyone', 'friends', 'nobody')),
  share_app_activity boolean not null default false,   -- Android: show the app I'm using
  share_web_activity boolean not null default false,   -- browser extension: show the site I'm on
  message_privacy    text not null default 'everyone'
                     check (message_privacy in ('everyone', 'friends')),  -- who can start a chat with me
  -- set by admins only
  verified      text check (verified in ('person', 'creator', 'business', 'official')),
  is_bot        boolean not null default false,
  is_page       boolean not null default false,
  page_category text not null default '' check (char_length(page_category) <= 40),
  is_founder    boolean not null default false,
  is_admin      boolean not null default false,
  created_at    timestamptz not null default now(),
  check (is_bot or username !~ 'bot$')   -- only bots may have usernames ending in "bot"
);

create table public.profile_owners (
  profile_id  uuid primary key references public.profiles (id) on delete cascade,
  owner_id    uuid not null references auth.users (id) on delete cascade,
  is_main     boolean not null default false
);
create index profile_owners_owner_idx on public.profile_owners (owner_id);
create unique index profile_owners_one_main_idx on public.profile_owners (owner_id) where is_main;

-- Which profile each account is currently using.
create table public.account_settings (
  owner_id        uuid primary key references auth.users (id) on delete cascade,
  active_profile  uuid references public.profiles (id) on delete set null
);

-- Pages are profiles run by one or more accounts (like Facebook Pages).
create table public.page_admins (
  id          bigint generated always as identity primary key,
  page_id     uuid not null references public.profiles (id) on delete cascade,
  owner_id    uuid not null references auth.users (id) on delete cascade,
  added_via   uuid references public.profiles (id) on delete set null,   -- which profile of theirs was added
  role        text not null default 'admin' check (role in ('owner', 'admin')),
  created_at  timestamptz not null default now(),
  unique (page_id, owner_id)
);
create index page_admins_owner_idx on public.page_admins (owner_id);

-- Groups (communities): public or private, with admins and moderators.
create table public.communities (
  id           uuid primary key default gen_random_uuid(),
  slug         text not null unique check (slug ~ '^[a-z0-9-]{3,40}$'),
  name         text not null check (char_length(trim(name)) between 1 and 60),
  description  text not null default '' check (char_length(description) <= 500),
  cover_url    text check (cover_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/photos/'),
  privacy      text not null default 'public' check (privacy in ('public', 'private')),
  created_by   uuid references public.profiles (id) on delete set null,
  created_at   timestamptz not null default now()
);

create table public.community_members (
  id            bigint generated always as identity primary key,
  community_id  uuid not null references public.communities (id) on delete cascade,
  profile_id    uuid not null references public.profiles (id) on delete cascade,
  role          text not null default 'member' check (role in ('admin', 'moderator', 'member')),
  status        text not null default 'member' check (status in ('member', 'requested')),
  joined_at     timestamptz not null default now(),
  unique (community_id, profile_id)
);
create index community_members_profile_idx on public.community_members (profile_id);

create table public.posts (
  id          bigint generated always as identity primary key,
  author_id   uuid not null references public.profiles (id) on delete cascade,
  body        text not null default '' check (char_length(body) <= 280),
  audience    text not null default 'public' check (audience in ('public', 'friends')),
  community_id uuid references public.communities (id) on delete cascade,   -- set for posts in a group
  image_url   text check (image_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/photos/'),
  created_at  timestamptz not null default now(),
  check (char_length(trim(body)) > 0 or image_url is not null)
);
create index posts_created_idx on public.posts (created_at desc);
create index posts_author_idx  on public.posts (author_id);
create index posts_community_idx on public.posts (community_id, created_at desc) where community_id is not null;

create table public.likes (
  post_id     bigint not null references public.posts (id) on delete cascade,
  user_id     uuid   not null references public.profiles (id) on delete cascade,
  created_at  timestamptz not null default now(),
  primary key (post_id, user_id)
);

create table public.comments (
  id          bigint generated always as identity primary key,
  post_id     bigint not null references public.posts (id) on delete cascade,
  author_id   uuid   not null references public.profiles (id) on delete cascade,
  body        text   not null check (char_length(trim(body)) between 1 and 500),
  created_at  timestamptz not null default now()
);
create index comments_post_idx on public.comments (post_id);

-- Reposts: puts someone else's post on your profile. No "share" button.
create table public.reposts (
  post_id     bigint not null references public.posts (id) on delete cascade,
  profile_id  uuid   not null references public.profiles (id) on delete cascade,
  created_at  timestamptz not null default now(),
  primary key (post_id, profile_id)
);
create index reposts_profile_idx on public.reposts (profile_id, created_at desc);

-- Friend requests. status 'pending' until the other person accepts.
create table public.friendships (
  id          bigint generated always as identity primary key,   -- live updates of removals show only this
  requester   uuid not null references public.profiles (id) on delete cascade,
  addressee   uuid not null references public.profiles (id) on delete cascade,
  status      text not null default 'pending' check (status in ('pending', 'accepted')),
  created_at  timestamptz not null default now(),
  unique (requester, addressee),
  check (requester <> addressee)
);
-- Only one friendship row per pair, whichever person asked first.
create unique index friendships_pair_idx
  on public.friendships (least(requester, addressee), greatest(requester, addressee));

create table public.blocks (
  blocker     uuid not null references public.profiles (id) on delete cascade,
  blocked     uuid not null references public.profiles (id) on delete cascade,
  created_at  timestamptz not null default now(),
  primary key (blocker, blocked),
  check (blocker <> blocked)
);

create table public.reports (
  id          bigint generated always as identity primary key,
  reporter    uuid   not null references public.profiles (id) on delete cascade,
  post_id     bigint references public.posts (id) on delete set null,
  -- a copy of what was reported, kept even if it is deleted afterwards
  reported_body    text,
  reported_image   text,
  reported_author  uuid references public.profiles (id) on delete set null,
  reason      text   not null default '' check (char_length(reason) <= 300),
  resolved    boolean not null default false,
  created_at  timestamptz not null default now()
);


-- Banned accounts: a ban covers every profile and bot of that person.
create table public.banned_accounts (
  owner_id    uuid primary key references auth.users (id) on delete cascade,
  reason      text not null default '' check (char_length(reason) <= 300),
  created_at  timestamptz not null default now()
);

-- Requests for a blue tick, reviewed by admins.
create table public.verification_requests (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null references public.profiles (id) on delete cascade,
  kind        text not null check (kind in ('person', 'creator', 'business')),
  note        text not null default '' check (char_length(note) <= 500),
  link        text not null default '' check (char_length(link) <= 300),
  status      text not null default 'pending' check (status in ('pending', 'approved', 'declined')),
  created_at  timestamptz not null default now(),
  reviewed_at timestamptz
);
create unique index verification_one_pending_idx on public.verification_requests (profile_id) where status = 'pending';


-- ------------------------------------------------------------
-- 2. Helper functions
-- ------------------------------------------------------------

-- The profile the signed-in account is using right now.
-- True if the signed-in account owns this profile (main or alternative)
-- or is an admin of this page.
create function public.owns(p uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.profile_owners where profile_id = p and owner_id = auth.uid())
      or exists (select 1 from public.page_admins where page_id = p and owner_id = auth.uid());
$$;

-- The profile (or page) the signed-in account is using right now.
create function public.me()
returns uuid language sql stable security definer set search_path = public as $$
  select coalesce(
    (select a.active_profile from public.account_settings a
      where a.owner_id = auth.uid() and a.active_profile is not null and public.owns(a.active_profile)),
    (select profile_id from public.profile_owners where owner_id = auth.uid() and is_main)
  );
$$;

create function public.is_page(p uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce((select is_page from public.profiles where id = p), false);
$$;

create function public.is_banned()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.banned_accounts where owner_id = auth.uid());
$$;

-- Is the person who owns this profile or page banned? (page co-admins
-- can't keep posting as a page whose owner is banned)
create function public.owner_banned(p uuid)
returns boolean language plpgsql stable security definer set search_path = public as $$
begin
  return exists (select 1 from public.banned_accounts where owner_id = public.owner_of(p));
end;
$$;

-- True if either person has blocked the other.
create function public.blocked_either(a uuid, b uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from public.blocks
    where (blocker = a and blocked = b) or (blocker = b and blocked = a)
  );
$$;

-- True if person a has blocked person b.
create function public.has_blocked(a uuid, b uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.blocks where blocker = a and blocked = b);
$$;

create function public.are_friends(a uuid, b uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from public.friendships
    where status = 'accepted'
      and ((requester = a and addressee = b) or (requester = b and addressee = a))
  );
$$;

-- Group helpers: the role of the profile in use, and whether it can see a group's posts.
create function public.community_role(c uuid)
returns text language sql stable security definer set search_path = public as $$
  select role from public.community_members where community_id = c and profile_id = public.me() and status = 'member';
$$;

create function public.can_see_community(c uuid)
returns boolean language plpgsql stable security definer set search_path = public as $$
begin
  return (select privacy from public.communities where id = c) = 'public'
      or public.community_role(c) is not null
      or public.is_admin();
end;
$$;

-- Can the profile in use see this post? (author, audience, group, blocks)
create function public.can_see_post(p bigint)
returns boolean language plpgsql stable security definer set search_path = public as $$
declare
  v_author uuid;
  v_audience text;
  v_community uuid;
begin
  select author_id, audience, community_id into v_author, v_audience, v_community from public.posts where id = p;
  if v_author is null then return false; end if;
  if public.owns(v_author) or public.is_admin() then return true; end if;
  if public.blocked_either(public.me(), v_author) then return false; end if;
  if v_community is not null then return public.can_see_community(v_community); end if;
  return v_audience = 'public' or public.are_friends(public.me(), v_author);
end;
$$;

-- Who wrote a post, even when the post is hidden from you by a block.
create function public.post_author(p bigint)
returns uuid language sql stable security definer set search_path = public as $$
  select author_id from public.posts where id = p;
$$;

create function public.is_admin()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from public.profile_owners po
    join public.profiles p on p.id = po.profile_id
    where po.owner_id = auth.uid() and p.is_admin
  );
$$;

-- Called by the sign-up page before creating the account, so people
-- get a clear message instead of a generic error. Returns null when all
-- is fine, otherwise 'bad_code', 'bad_username' or 'taken'
-- (the app shows these in English or Bangla).
create function public.check_signup(p_code text, p_username text)
returns text language plpgsql stable security definer set search_path = public as $$
begin
  if not exists (select 1 from public.invite_codes
                 where code = upper(trim(p_code)) and uses_left > 0) then
    return 'bad_code';
  end if;
  if not public.valid_username(p_username) or p_username ~ 'bot$' then
    return 'bad_username';
  end if;
  if exists (select 1 from public.profiles where username = p_username) then
    return 'taken';
  end if;
  return null;
end;
$$;

-- Live check while typing a username: 'ok', 'bad_username' or 'taken'.
-- (Usernames are public anyway, so this reveals nothing private.)
create function public.username_status(p_username text)
returns text language plpgsql stable security definer set search_path = public as $$
declare
  v text := lower(trim(p_username));
begin
  if not public.valid_username(v) or v ~ 'bot$' then return 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v) then return 'taken'; end if;
  return 'ok';
end;
$$;

-- Runs automatically when someone signs up: uses up one invite and
-- creates their profile. Sign-up fails if the invite code is wrong.
create function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_code     text := upper(trim(new.raw_user_meta_data ->> 'invite_code'));
  v_username text := lower(trim(new.raw_user_meta_data ->> 'username'));
  v_name     text := nullif(trim(new.raw_user_meta_data ->> 'display_name'), '');
  v_profile  uuid;
begin
  update public.invite_codes set uses_left = uses_left - 1
   where code = v_code and uses_left > 0;
  if not found then
    raise exception 'Invalid invite code';
  end if;

  insert into public.profiles (username, display_name)
  values (v_username, coalesce(v_name, v_username))
  returning id into v_profile;
  insert into public.profile_owners (profile_id, owner_id, is_main) values (v_profile, new.id, true);
  insert into public.account_settings (owner_id, active_profile) values (new.id, v_profile);
  return new;
end;
$$;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- Lets a person delete their own account and all their profiles.
-- Everything they posted, liked or commented is deleted with it.
create function public.delete_my_account()
returns void language plpgsql security definer set search_path = public as $$
begin
  delete from public.profiles
   where id in (select profile_id from public.profile_owners where owner_id = auth.uid());
  delete from public.profiles
   where id in (select profile_id from public.bots where owner_id = auth.uid());
  delete from public.profiles
   where id in (select page_id from public.page_admins where owner_id = auth.uid() and role = 'owner');
  delete from auth.users where id = auth.uid();
end;
$$;

-- Alternative profiles: create (up to 3), switch, delete.
-- Errors: 'limit', 'bad_username', 'taken'.
create function public.create_profile(p_username text, p_display_name text)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(p_username));
  v_name     text := nullif(trim(p_display_name), '');
  v_id       uuid;
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;
  if (select count(*) from public.profile_owners where owner_id = auth.uid() and not is_main) >= 3 then
    raise exception 'limit';
  end if;
  if public.is_banned() then
    raise exception 'banned';
  end if;
  if not public.valid_username(v_username) or v_username ~ 'bot$' then
    raise exception 'bad_username';
  end if;
  if exists (select 1 from public.profiles where username = v_username) then
    raise exception 'taken';
  end if;
  insert into public.profiles (username, display_name)
  values (v_username, coalesce(v_name, v_username))
  returning id into v_id;
  insert into public.profile_owners (profile_id, owner_id, is_main) values (v_id, auth.uid(), false);
  return v_id;
end;
$$;

create function public.set_active_profile(p uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.owns(p) then
    raise exception 'not your profile';
  end if;
  insert into public.account_settings (owner_id, active_profile) values (auth.uid(), p)
  on conflict (owner_id) do update set active_profile = excluded.active_profile;
end;
$$;

-- Deletes one alternative profile and everything it posted. The main
-- profile can only go by deleting the whole account.
create function public.delete_profile(p uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.profile_owners
                 where profile_id = p and owner_id = auth.uid() and not is_main) then
    raise exception 'not an alternative profile of yours';
  end if;
  delete from public.profiles where id = p;
end;
$$;

-- Admins only: the other profiles that belong to the same person.
create function public.linked_profiles(p uuid)
returns table (id uuid, username text, display_name text, is_main boolean)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.is_admin() then
    raise exception 'admins only';
  end if;
  return query
    select pr.id, pr.username, pr.display_name, o.is_main
      from public.profile_owners o
      join public.profiles pr on pr.id = o.profile_id
     where o.owner_id = public.owner_of(p)
     order by o.is_main desc, pr.created_at;
end;
$$;

revoke execute on function public.is_banned(), public.is_page(uuid), public.owner_banned(uuid) from public, anon;
grant execute on function public.is_banned(), public.is_page(uuid), public.owner_banned(uuid) to authenticated;
revoke execute on function public.can_see_post(bigint), public.community_role(uuid), public.can_see_community(uuid) from public, anon;
grant execute on function public.can_see_post(bigint), public.community_role(uuid), public.can_see_community(uuid) to authenticated;
revoke execute on function public.me(), public.owns(uuid), public.blocked_either(uuid, uuid),
  public.has_blocked(uuid, uuid), public.post_author(bigint), public.is_admin(),
  public.delete_my_account(), public.create_profile(text, text), public.set_active_profile(uuid),
  public.delete_profile(uuid), public.linked_profiles(uuid) from public, anon;
grant execute on function public.me(), public.owns(uuid), public.blocked_either(uuid, uuid),
  public.has_blocked(uuid, uuid), public.post_author(bigint), public.is_admin(),
  public.delete_my_account(), public.create_profile(text, text), public.set_active_profile(uuid),
  public.delete_profile(uuid), public.linked_profiles(uuid) to authenticated;
grant execute on function public.check_signup(text, text), public.username_status(text) to anon, authenticated;


-- ------------------------------------------------------------
-- 3. Badges, worked out by the database so nobody can fake them
-- ------------------------------------------------------------

create view public.profile_badges as
select
  p.id,
  array_remove(array[
    case when p.is_founder                    then 'founder'           end,
    case when r.join_rank <= 100              then 'early_member'      end,   -- main profiles only
    case when coalesce(s.post_count, 0)  >= 3 then 'top_poster'        end,
    case when coalesce(s.photo_count, 0) >= 1 then 'photographer'      end,
    case when coalesce(c.comment_count, 0) >= 3 then 'conversationalist' end,
    case when coalesce(l.like_count, 0)  >= 5 then 'popular'           end
  ], null) as badges
from public.profiles p
left join (select pr.id, row_number() over (order by pr.created_at) as join_rank
             from public.profiles pr
             join public.profile_owners o on o.profile_id = pr.id and o.is_main) r on r.id = p.id
left join (select author_id,
                  count(*) as post_count,
                  count(*) filter (where image_url is not null) as photo_count
             from public.posts group by author_id) s on s.author_id = p.id
left join (select author_id, count(*) as comment_count
             from public.comments group by author_id) c on c.author_id = p.id
left join (select po.author_id, count(*) as like_count
             from public.likes lk
             join public.posts po on po.id = lk.post_id
             join public.profile_owners liker  on liker.profile_id  = lk.user_id
             join public.profile_owners author on author.profile_id = po.author_id
            where liker.owner_id <> author.owner_id   -- likes from your own profiles don't count
            group by po.author_id) l on l.author_id = p.id;

revoke all on public.profile_badges from anon;
grant select on public.profile_badges to authenticated;


-- ------------------------------------------------------------
-- 4. Security rules (row level security)
-- ------------------------------------------------------------

alter table public.invite_codes enable row level security;   -- only admins; sign-up uses the functions above
alter table public.profiles     enable row level security;
alter table public.profile_owners   enable row level security;
alter table public.account_settings enable row level security;
alter table public.posts        enable row level security;
alter table public.likes        enable row level security;
alter table public.comments     enable row level security;
alter table public.reposts      enable row level security;
alter table public.friendships  enable row level security;
alter table public.blocks       enable row level security;
alter table public.reports      enable row level security;

-- Profiles: signed-in people can see everyone except people who blocked them.
create policy "profiles readable" on public.profiles for select to authenticated
  using (public.owns(id) or public.is_admin() or not public.has_blocked(id, public.me()));
create policy "edit own profiles" on public.profiles for update to authenticated
  using (public.owns(id)) with check (public.owns(id) and not public.is_banned());

-- Who owns which profile: only the owner and admins. Changed only by the functions above.
create policy "see own profile links" on public.profile_owners for select to authenticated
  using (owner_id = auth.uid() or public.is_admin());
create policy "see own settings" on public.account_settings for select to authenticated
  using (owner_id = auth.uid());
revoke insert, update, delete on public.profile_owners, public.account_settings from anon, authenticated;
-- People may only change these columns, never is_admin or is_founder.
revoke update on public.profiles from anon, authenticated;
grant update (username, display_name, bio, avatar_url, status, activity,
              status_visibility, share_app_activity, share_web_activity, message_privacy,
              cover_url, follow_privacy)
  on public.profiles to authenticated;

-- Posts
create policy "posts readable" on public.posts for select to authenticated
  using (public.owns(author_id) or public.is_admin()
         or (not public.blocked_either(public.me(), author_id)
             and case when community_id is not null then public.can_see_community(community_id)
                      else audience = 'public' or public.are_friends(public.me(), author_id) end));
create policy "create own posts" on public.posts for insert to authenticated
  with check (public.owns(author_id) and not public.is_banned() and not public.owner_banned(author_id)
              and (community_id is null or public.community_role(community_id) is not null));
create policy "delete own posts, admins and group moderators any" on public.posts for delete to authenticated
  using (public.owns(author_id) or public.is_admin()
         or (community_id is not null and public.community_role(community_id) in ('admin', 'moderator')));

-- Likes
create policy "likes readable" on public.likes for select to authenticated
  using (public.can_see_post(post_id));
create policy "like as yourself" on public.likes for insert to authenticated
  with check (public.owns(user_id) and not public.is_banned() and public.can_see_post(post_id)
              and not public.blocked_either(user_id, public.post_author(post_id)));
create policy "unlike your own like" on public.likes for delete to authenticated
  using (public.owns(user_id));

-- Comments
create policy "comments readable" on public.comments for select to authenticated
  using (public.can_see_post(post_id)
         and (public.owns(author_id) or public.is_admin() or not public.blocked_either(public.me(), author_id)));
create policy "comment as yourself" on public.comments for insert to authenticated
  with check (public.owns(author_id) and not public.is_banned() and not public.owner_banned(author_id)
              and public.can_see_post(post_id)
              and not public.blocked_either(author_id, public.post_author(post_id)));
create policy "delete own comments, admins any" on public.comments for delete to authenticated
  using (public.owns(author_id) or public.is_admin());

-- Reposts (not of your own posts, not across a block)
create policy "reposts readable" on public.reposts for select to authenticated
  using (public.owns(profile_id) or public.is_admin()
         or (public.can_see_post(post_id) and not public.blocked_either(public.me(), profile_id)));
create policy "repost as yourself" on public.reposts for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned()
              and public.can_see_post(post_id)
              and (select audience = 'public'
                          and (community_id is null or (select privacy from public.communities c where c.id = community_id) = 'public')
                     from public.posts where id = post_id)   -- only public posts can be reposted
              and not public.owns(public.post_author(post_id))
              and not public.blocked_either(profile_id, public.post_author(post_id)));
create policy "undo your repost" on public.reposts for delete to authenticated
  using (public.owns(profile_id));

-- Friendships
create policy "see your friendships" on public.friendships for select to authenticated
  using (public.owns(requester) or public.owns(addressee));
create policy "send friend requests" on public.friendships for insert to authenticated
  with check (public.owns(requester) and status = 'pending' and not public.is_banned()
              and not public.is_page(requester) and not public.is_page(addressee)
              and not public.blocked_either(requester, addressee));
create policy "accept requests sent to you" on public.friendships for update to authenticated
  using (public.owns(addressee))
  with check (public.owns(addressee) and status = 'accepted'
              and not public.blocked_either(requester, addressee));
-- Accepting may only change the status, never who the request is from.
revoke update on public.friendships from anon, authenticated;
grant update (status) on public.friendships to authenticated;
create policy "remove friendships" on public.friendships for delete to authenticated
  using (public.owns(requester) or public.owns(addressee));

-- Blocks
create policy "see your blocks" on public.blocks for select to authenticated
  using (public.owns(blocker));
create policy "block people" on public.blocks for insert to authenticated
  with check (public.owns(blocker));
create policy "unblock people" on public.blocks for delete to authenticated
  using (public.owns(blocker));

-- Reports: anyone can report, only admins can read and resolve.
create policy "report posts" on public.reports for insert to authenticated
  with check (public.owns(reporter) and resolved = false);
create policy "admins read reports" on public.reports for select to authenticated
  using (public.is_admin());
create policy "admins resolve reports" on public.reports for update to authenticated
  using (public.is_admin()) with check (public.is_admin());

-- Invite codes: admins create and turn them off from the Admin page.
create policy "admins manage invites" on public.invite_codes for all to authenticated
  using (public.is_admin()) with check (public.is_admin());

-- Blocking someone also ends any friendship with them.
create function public.end_friendship_on_block()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  delete from public.friendships
   where (requester = new.blocker and addressee = new.blocked)
      or (requester = new.blocked and addressee = new.blocker);
  return new;
end;
$$;
create trigger on_block_created
  after insert on public.blocks
  for each row execute function public.end_friendship_on_block();


-- ------------------------------------------------------------
-- 5. Photo storage
-- ------------------------------------------------------------

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('photos', 'photos', true, 5242880, array['image/jpeg', 'image/png', 'image/webp', 'image/gif']);

-- Photos go into a folder named after the PROFILE that posts them, so a
-- photo's address never links an alternative profile to the main one.
create function public.owns_folder(name text)
returns boolean language sql stable security definer set search_path = public as $$
  select (storage.foldername(name))[1] ~ '^[0-9a-f-]{36}$'
     and public.owns(((storage.foldername(name))[1])::uuid);
$$;
revoke execute on function public.owns_folder(text) from public, anon;
grant execute on function public.owns_folder(text) to authenticated;

create policy "upload own photos" on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and public.owns_folder(name) and not public.is_banned());
create policy "list own photos" on storage.objects for select to authenticated
  using (bucket_id = 'photos' and exists (
    select 1 from public.profile_owners
     where profile_id::text = (storage.foldername(name))[1] and owner_id = auth.uid()));
create policy "delete own photos" on storage.objects for delete to authenticated
  using (bucket_id = 'photos' and public.owns_folder(name));


-- ------------------------------------------------------------
-- 6. Notifications (made automatically by the database)
-- ------------------------------------------------------------

create table public.notifications (
  id          bigint generated always as identity primary key,
  user_id     uuid   not null references public.profiles (id) on delete cascade,  -- who gets it
  actor_id    uuid   not null references public.profiles (id) on delete cascade,  -- who did it
  kind        text   not null check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept',
                                                 'mention', 'verified', 'follow', 'relationship',
                                                 'group_approved', 'page_admin')),
  post_id     bigint references public.posts (id) on delete cascade,
  chat_id     uuid,   -- for mentions; linked to chats further down
  read        boolean not null default false,
  created_at  timestamptz not null default now()
);
create index notifications_user_idx on public.notifications (user_id, created_at desc);
-- Liking (or reposting), undoing and doing it again gives only one notification.
create unique index notifications_one_like_idx
  on public.notifications (user_id, actor_id, post_id, kind) where kind in ('like', 'repost');

alter table public.notifications enable row level security;
create policy "read own notifications" on public.notifications for select to authenticated
  using (public.owns(user_id));
create policy "mark own notifications read" on public.notifications for update to authenticated
  using (public.owns(user_id)) with check (public.owns(user_id));
create policy "clear own notifications" on public.notifications for delete to authenticated
  using (public.owns(user_id));
-- People can only change the "read" flag; only the database creates notifications.
revoke insert, update on public.notifications from anon, authenticated;
grant update (read) on public.notifications to authenticated;

create function public.notify(p_user uuid, p_actor uuid, p_kind text, p_post bigint, p_chat uuid default null)
returns void language plpgsql security definer set search_path = public as $$
begin
  if p_user is null or p_user = p_actor or public.blocked_either(p_user, p_actor)
     or (select is_bot from public.profiles where id = p_user) then
    return;
  end if;
  if p_kind in ('like', 'repost') then
    insert into public.notifications (user_id, actor_id, kind, post_id)
    values (p_user, p_actor, p_kind, p_post)
    on conflict (user_id, actor_id, post_id, kind) where kind in ('like', 'repost') do nothing;
  else
    insert into public.notifications (user_id, actor_id, kind, post_id, chat_id)
    values (p_user, p_actor, p_kind, p_post, p_chat);
  end if;
end;
$$;
revoke all on function public.notify(uuid, uuid, text, bigint, uuid) from public, anon, authenticated;

create function public.on_like_added()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  perform public.notify((select author_id from public.posts where id = new.post_id), new.user_id, 'like', new.post_id);
  return new;
end;
$$;
create trigger notify_like after insert on public.likes
  for each row execute function public.on_like_added();

create function public.on_comment_added()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  perform public.notify((select author_id from public.posts where id = new.post_id), new.author_id, 'comment', new.post_id);
  return new;
end;
$$;
create trigger notify_comment after insert on public.comments
  for each row execute function public.on_comment_added();

create function public.on_repost_added()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  perform public.notify((select author_id from public.posts where id = new.post_id), new.profile_id, 'repost', new.post_id);
  return new;
end;
$$;
create trigger notify_repost after insert on public.reposts
  for each row execute function public.on_repost_added();

create function public.on_friendship_changed()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    perform public.notify(new.addressee, new.requester, 'friend_request', null);
  elsif tg_op = 'UPDATE' and new.status = 'accepted' and old.status = 'pending' then
    perform public.notify(new.requester, new.addressee, 'friend_accept', null);
    update public.notifications set read = true
     where user_id = new.addressee and actor_id = new.requester and kind = 'friend_request';
  elsif tg_op = 'DELETE' and old.status = 'pending' then
    -- A cancelled or declined request disappears from the list.
    delete from public.notifications
     where user_id = old.addressee and actor_id = old.requester and kind = 'friend_request';
  end if;
  return null;
end;
$$;
create trigger notify_friendship after insert or update or delete on public.friendships
  for each row execute function public.on_friendship_changed();


-- ------------------------------------------------------------
-- 7. Live status (who is online and what they're doing)
-- ------------------------------------------------------------
-- Each open app writes its state here every ~25 seconds. Someone whose
-- row is older than about a minute shows as Offline. The database only
-- lets people see rows that the owner's privacy setting allows.

create table public.presence (
  user_id     uuid primary key references public.profiles (id) on delete cascade,
  state       text not null default 'online' check (state in ('online', 'away', 'dnd', 'playing')),
  activity    text not null default '' check (char_length(activity) <= 60),
  source      text not null default 'manual' check (source in ('manual', 'app', 'web')),
  updated_at  timestamptz not null default now()
);

-- The clock is set by the database, so nobody can fake being online.
create function public.presence_touch()
returns trigger language plpgsql as $$
begin
  new.updated_at := now();
  return new;
end;
$$;
create trigger presence_touch before insert or update on public.presence
  for each row execute function public.presence_touch();

-- Can the profile in use see this profile's status?
create function public.can_see_status(p uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select public.owns(p) or (
    not public.blocked_either(public.me(), p)
    and case (select status_visibility from public.profiles where id = p)
          when 'everyone' then true
          when 'friends'  then public.are_friends(public.me(), p)
          else false
        end
  );
$$;

revoke execute on function public.are_friends(uuid, uuid), public.can_see_status(uuid) from public, anon;
grant execute on function public.are_friends(uuid, uuid), public.can_see_status(uuid) to authenticated;

alter table public.presence enable row level security;
create policy "see allowed status" on public.presence for select to authenticated
  using (public.can_see_status(user_id));
create policy "set own status" on public.presence for insert to authenticated
  with check (public.owns(user_id));
create policy "update own status" on public.presence for update to authenticated
  using (public.owns(user_id)) with check (public.owns(user_id));
create policy "clear own status" on public.presence for delete to authenticated
  using (public.owns(user_id));


-- ------------------------------------------------------------
-- 7b. Notes: a short line above your picture, gone after 24 hours
-- ------------------------------------------------------------

create table public.notes (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null unique references public.profiles (id) on delete cascade,   -- one note each
  body        text not null check (char_length(trim(body)) between 1 and 60),
  audience    text not null default 'friends' check (audience in ('friends', 'everyone')),
  created_at  timestamptz not null default now(),
  expires_at  timestamptz not null default now() + interval '24 hours'
);

-- Times are set by the database: every new or changed note lasts 24 hours.
create function public.notes_before_write()
returns trigger language plpgsql as $$
begin
  new.created_at := now();
  new.expires_at := now() + interval '24 hours';
  return new;
end;
$$;
create trigger notes_before_write before insert or update on public.notes
  for each row execute function public.notes_before_write();

alter table public.notes enable row level security;
create policy "see notes you are allowed to" on public.notes for select to authenticated
  using (public.owns(profile_id)   -- you always see your own, even expired, so you can replace it
         or (expires_at > now()
             and not public.blocked_either(public.me(), profile_id)
             and (audience = 'everyone' or public.are_friends(public.me(), profile_id))));
create policy "write own note" on public.notes for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned() and not public.owner_banned(profile_id));
create policy "change own note" on public.notes for update to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id) and not public.is_banned());
create policy "delete own note" on public.notes for delete to authenticated
  using (public.owns(profile_id));


-- ------------------------------------------------------------
-- 7c. Profile details (relationship, places, work, hobbies...)
-- ------------------------------------------------------------
-- Kept apart from profiles so each person can choose who sees them.

create table public.profile_details (
  profile_id          uuid primary key references public.profiles (id) on delete cascade,
  visibility          text not null default 'friends' check (visibility in ('everyone', 'friends', 'only_me')),
  current_city        text not null default '' check (char_length(current_city) <= 60),
  hometown            text not null default '' check (char_length(hometown) <= 60),
  places              text[] not null default '{}' check (cardinality(places) <= 10 and char_length(array_to_string(places, '|')) <= 600),
  work                text not null default '' check (char_length(work) <= 80),
  education           text not null default '' check (char_length(education) <= 80),
  hobbies             text[] not null default '{}' check (cardinality(hobbies) <= 15 and char_length(array_to_string(hobbies, '|')) <= 450),
  website             text not null default '' check (website = '' or (website ~ '^https?://' and char_length(website) <= 200)),
  birthday            date check (birthday between '1900-01-01' and current_date),
  relationship_status text check (relationship_status in ('single', 'in_relationship', 'engaged', 'married',
                                  'civil_union', 'domestic_partnership', 'open', 'complicated', 'separated',
                                  'divorced', 'widowed')),
  partner             uuid references public.profiles (id) on delete set null,   -- only set once both confirm
  updated_at          timestamptz not null default now()
);

alter table public.profile_details enable row level security;
create policy "see allowed details" on public.profile_details for select to authenticated
  using (public.owns(profile_id) or public.is_admin()
         or (not public.blocked_either(public.me(), profile_id)
             and case visibility when 'everyone' then true
                                 when 'friends' then public.are_friends(public.me(), profile_id)
                                 else false end));
create policy "add own details" on public.profile_details for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned());
create policy "edit own details" on public.profile_details for update to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id) and not public.is_banned());
-- The partner is set only by confirm_relationship below.
revoke insert, update on public.profile_details from anon, authenticated;
grant insert (profile_id, visibility, current_city, hometown, places, work, education, hobbies, website,
              birthday, relationship_status) on public.profile_details to authenticated;
grant update (visibility, current_city, hometown, places, work, education, hobbies, website,
              birthday, relationship_status) on public.profile_details to authenticated;

create function public.profile_details_touch()
returns trigger language plpgsql as $$
begin
  new.updated_at := now();
  -- Single, divorced or widowed: nobody to be "with".
  if new.relationship_status is null or new.relationship_status in ('single', 'divorced', 'widowed', 'separated') then
    new.partner := null;
  end if;
  return new;
end;
$$;
create trigger profile_details_touch before insert or update on public.profile_details
  for each row execute function public.profile_details_touch();

-- When someone's partner is removed (status changed, or ended), the other
-- person's profile stops showing them too.
create function public.profile_details_partner_cleanup()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.partner is not null and new.partner is distinct from old.partner then
    update public.profile_details set partner = null where profile_id = old.partner and partner = new.profile_id;
  end if;
  return null;
end;
$$;
create trigger profile_details_partner_cleanup after update on public.profile_details
  for each row execute function public.profile_details_partner_cleanup();

-- "In a relationship with X" needs X to confirm, like Facebook.
create table public.relationship_requests (
  id            bigint generated always as identity primary key,
  from_profile  uuid not null unique references public.profiles (id) on delete cascade,   -- one at a time
  to_profile    uuid not null references public.profiles (id) on delete cascade,
  created_at    timestamptz not null default now(),
  check (from_profile <> to_profile)
);
alter table public.relationship_requests enable row level security;
create policy "see requests you sent or got" on public.relationship_requests for select to authenticated
  using (public.owns(from_profile) or public.owns(to_profile));
create policy "ask a friend" on public.relationship_requests for insert to authenticated
  with check (public.owns(from_profile) and not public.is_banned() and public.are_friends(from_profile, to_profile));
create policy "cancel or decline" on public.relationship_requests for delete to authenticated
  using (public.owns(from_profile) or public.owns(to_profile));
revoke update on public.relationship_requests from anon, authenticated;

create function public.on_relationship_request()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  perform public.notify(new.to_profile, new.from_profile, 'relationship', null);
  return new;
end;
$$;
create trigger on_relationship_request after insert on public.relationship_requests
  for each row execute function public.on_relationship_request();

-- The person named confirms: both profiles show each other.
create function public.confirm_relationship(p_request bigint)
returns void language plpgsql security definer set search_path = public as $$
declare
  r public.relationship_requests;
  v_status text;
begin
  select * into r from public.relationship_requests where id = p_request;
  if r.id is null or not public.owns(r.to_profile) then raise exception 'not found'; end if;
  if not public.are_friends(r.from_profile, r.to_profile) or public.blocked_either(r.from_profile, r.to_profile) then
    delete from public.relationship_requests where id = p_request;
    raise exception 'you are no longer friends';
  end if;
  -- anyone either of them was with before is cleared (both sides, via the trigger)
  update public.profile_details set partner = null where profile_id in (r.from_profile, r.to_profile) and partner is not null;
  select coalesce(relationship_status, 'in_relationship') into v_status from public.profile_details where profile_id = r.from_profile;
  if v_status is null or v_status in ('single', 'divorced', 'widowed', 'separated') then v_status := 'in_relationship'; end if;
  insert into public.profile_details (profile_id, relationship_status) values (r.from_profile, v_status)
    on conflict (profile_id) do update set relationship_status = v_status;
  update public.profile_details set partner = r.to_profile where profile_id = r.from_profile;
  insert into public.profile_details (profile_id, relationship_status) values (r.to_profile, v_status)
    on conflict (profile_id) do update set relationship_status = v_status;
  update public.profile_details set partner = r.from_profile where profile_id = r.to_profile;
  delete from public.relationship_requests where id = p_request;
end;
$$;

-- Either person ends it: both go back to no partner.
create function public.end_relationship()
returns void language plpgsql security definer set search_path = public as $$
declare
begin
  -- the cleanup trigger also clears the other person's side
  update public.profile_details set partner = null, relationship_status = null where profile_id = public.me();
end;
$$;

revoke execute on function public.confirm_relationship(bigint), public.end_relationship() from public, anon;
grant execute on function public.confirm_relationship(bigint), public.end_relationship() to authenticated;


-- ------------------------------------------------------------
-- 7d. Follows
-- ------------------------------------------------------------
-- Follow anyone (unless they allow friends only). Followers see Public
-- posts; friends see everything anyway. Friends are NOT auto-followed,
-- because public follow lists would then reveal private friend lists.

create table public.follows (
  id          bigint generated always as identity primary key,
  follower    uuid not null references public.profiles (id) on delete cascade,
  followee    uuid not null references public.profiles (id) on delete cascade,
  created_at  timestamptz not null default now(),
  unique (follower, followee),
  check (follower <> followee)
);
create index follows_followee_idx on public.follows (followee);

alter table public.follows enable row level security;
create policy "see follows" on public.follows for select to authenticated
  using (public.owns(follower) or public.owns(followee)
         or (not public.blocked_either(public.me(), follower) and not public.blocked_either(public.me(), followee)));
create policy "follow people" on public.follows for insert to authenticated
  with check (public.owns(follower) and not public.is_banned()
              and not public.blocked_either(follower, followee)
              and ((select follow_privacy from public.profiles where id = followee) = 'everyone'
                   or public.are_friends(follower, followee)));
create policy "unfollow or remove a follower" on public.follows for delete to authenticated
  using (public.owns(follower) or public.owns(followee));
revoke update on public.follows from anon, authenticated;

create function public.on_follow()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if not public.are_friends(new.follower, new.followee) then
    perform public.notify(new.followee, new.follower, 'follow', null);
  end if;
  return new;
end;
$$;
create trigger on_follow after insert on public.follows
  for each row execute function public.on_follow();

-- Blocking ends follows both ways.
create function public.follows_end_on_block()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  delete from public.follows
   where (follower = new.blocker and followee = new.blocked) or (follower = new.blocked and followee = new.blocker);
  return new;
end;
$$;
create trigger follows_end_on_block after insert on public.blocks
  for each row execute function public.follows_end_on_block();

create function public.follow_counts(p uuid)
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'followers', (select count(*) from public.follows where followee = p),
    'following', (select count(*) from public.follows where follower = p));
$$;
revoke execute on function public.follow_counts(uuid) from public, anon;
grant execute on function public.follow_counts(uuid) to authenticated;


-- ------------------------------------------------------------
-- 7e. Stories: photo or text, gone after 24 hours
-- ------------------------------------------------------------

create table public.stories (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null references public.profiles (id) on delete cascade,
  image_url   text check (image_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/photos/'),
  text_body   text not null default '' check (char_length(text_body) <= 200),
  bg          text not null default '#d9692b' check (bg ~ '^#[0-9a-fA-F]{6}$'),
  audience    text not null default 'friends' check (audience in ('friends', 'everyone')),
  created_at  timestamptz not null default now(),
  expires_at  timestamptz not null default now() + interval '24 hours',
  check (image_url is not null or char_length(trim(text_body)) > 0)
);
create index stories_profile_idx on public.stories (profile_id, created_at);

create function public.stories_before_insert()
returns trigger language plpgsql as $$
begin
  new.created_at := now();
  new.expires_at := now() + interval '24 hours';
  return new;
end;
$$;
create trigger stories_before_insert before insert on public.stories
  for each row execute function public.stories_before_insert();

alter table public.stories enable row level security;
create policy "see stories you are allowed to" on public.stories for select to authenticated
  using (public.owns(profile_id) or public.is_admin()
         or (expires_at > now() and not public.blocked_either(public.me(), profile_id)
             and (audience = 'everyone' or public.are_friends(public.me(), profile_id))));
create policy "post own stories" on public.stories for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned() and not public.owner_banned(profile_id));
create policy "delete own stories, admins any" on public.stories for delete to authenticated
  using (public.owns(profile_id) or public.is_admin());
revoke update on public.stories from anon, authenticated;

-- Who has seen each story. Only the story's owner sees the list.
create table public.story_views (
  id          bigint generated always as identity primary key,
  story_id    bigint not null references public.stories (id) on delete cascade,
  viewer      uuid not null references public.profiles (id) on delete cascade,
  viewed_at   timestamptz not null default now(),
  unique (story_id, viewer)
);
alter table public.story_views enable row level security;
create policy "owner sees viewers, you see your own views" on public.story_views for select to authenticated
  using (public.owns(viewer)
         or exists (select 1 from public.stories st where st.id = story_id and public.owns(st.profile_id)));
create policy "mark a story seen" on public.story_views for insert to authenticated
  with check (public.owns(viewer)
              and exists (select 1 from public.stories st where st.id = story_id
                          and not public.blocked_either(viewer, st.profile_id)));
revoke update, delete on public.story_views from anon, authenticated;


-- ------------------------------------------------------------
-- 8. Chat: one-to-one and group chats
-- ------------------------------------------------------------

create table public.chats (
  id              uuid primary key default gen_random_uuid(),
  kind            text not null check (kind in ('direct', 'group')),
  name            text check (char_length(name) <= 60),
  avatar_url      text,
  direct_key      text unique,   -- 'a:b' for one-to-one chats, so there is only one per pair
  created_by      uuid references public.profiles (id) on delete set null,
  created_at      timestamptz not null default now(),
  last_message_at timestamptz not null default now()
);

create table public.chat_members (
  id           bigint generated always as identity primary key,   -- live updates of removals show only this
  chat_id      uuid not null references public.chats (id) on delete cascade,
  profile_id   uuid not null references public.profiles (id) on delete cascade,
  role         text not null default 'member' check (role in ('admin', 'member')),
  last_read_id bigint not null default 0,   -- newest message this person has seen
  hidden       boolean not null default false,   -- one-to-one chat removed from your list until a new message
  joined_at    timestamptz not null default now(),
  unique (chat_id, profile_id)
);
create index chat_members_profile_idx on public.chat_members (profile_id);

create table public.messages (
  id          bigint generated always as identity primary key,
  chat_id     uuid not null references public.chats (id) on delete cascade,
  sender_id   uuid references public.profiles (id) on delete set null,   -- null = deleted account
  body        text not null default '' check (char_length(body) <= 4000),
  image_url   text check (image_url ~ '^https://[a-z0-9-]+\.supabase\.co/storage/v1/object/public/photos/'),
  reply_to    bigint references public.messages (id) on delete set null,
  created_at  timestamptz not null default now(),
  edited_at   timestamptz,
  deleted_at  timestamptz,
  check (deleted_at is not null or char_length(trim(body)) > 0 or image_url is not null)
);
create index messages_chat_idx on public.messages (chat_id, id desc);

alter table public.notifications
  add constraint notifications_chat_fkey foreign key (chat_id) references public.chats (id) on delete cascade;

-- Reports can now be about a post or a chat message.
alter table public.reports add column message_id bigint references public.messages (id) on delete set null;

-- Copy what is being reported into the report, so deleting it later
-- (or deleting the whole chat) doesn't destroy the evidence.
create function public.reports_before_insert()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if num_nonnulls(new.post_id, new.message_id) <> 1 then
    raise exception 'report one post or one message';
  end if;
  if new.post_id is not null then
    select body, image_url, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.posts where id = new.post_id;
  else
    select body, image_url, sender_id into new.reported_body, new.reported_image, new.reported_author
      from public.messages where id = new.message_id;
  end if;
  new.resolved := false;
  return new;
end;
$$;
create trigger reports_before_insert before insert on public.reports
  for each row execute function public.reports_before_insert();

-- Is one of the signed-in account's profiles in this chat?
create function public.in_chat(c uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.chat_members m where m.chat_id = c and public.owns(m.profile_id));
$$;

create function public.message_chat(m bigint)
returns uuid language sql stable security definer set search_path = public as $$
  select chat_id from public.messages where id = m;
$$;

-- May profile a start a chat with, or add to a group, profile b?
create function public.can_reach(a uuid, b uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select a <> b
     and not public.blocked_either(a, b)
     and (coalesce((select is_bot or message_privacy = 'everyone' from public.profiles where id = b), false)
          or public.are_friends(a, b));
$$;

-- May this profile send a message in this chat right now?
create function public.can_send(c uuid, sender uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.chat_members where chat_id = c and profile_id = sender)
     and not exists (   -- in one-to-one chats a block stops messages both ways
       select 1 from public.chats ch
       join public.chat_members other on other.chat_id = ch.id and other.profile_id <> sender
       where ch.id = c and ch.kind = 'direct' and public.blocked_either(sender, other.profile_id)
     );
$$;

alter table public.chats        enable row level security;
alter table public.chat_members enable row level security;
alter table public.messages     enable row level security;

create policy "see your chats" on public.chats for select to authenticated
  using (public.in_chat(id));
create policy "see members of your chats" on public.chat_members for select to authenticated
  using (public.in_chat(chat_id));
-- Admins never read private chats, except a message that someone reported.
create policy "see messages in your chats" on public.messages for select to authenticated
  using (public.in_chat(chat_id)
         or (public.is_admin() and exists (select 1 from public.reports r where r.message_id = messages.id)));
create policy "send messages" on public.messages for insert to authenticated
  with check (public.owns(sender_id) and not public.is_banned() and not public.owner_banned(sender_id)
              and public.can_send(chat_id, sender_id));
create policy "edit or delete own messages" on public.messages for update to authenticated
  using (public.owns(sender_id)) with check (public.owns(sender_id) and not public.is_banned());
create policy "mark as seen" on public.chat_members for update to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id));

-- Chats and members change only through the functions below.
revoke insert, update, delete on public.chats, public.chat_members from anon, authenticated;
grant update (last_read_id) on public.chat_members to authenticated;
revoke update, delete on public.messages from anon, authenticated;
grant update (body, deleted_at) on public.messages to authenticated;

-- A reported message must be from a chat you are in.
create policy "report messages from your chats" on public.reports as restrictive for insert to authenticated
  with check (message_id is null or public.in_chat(public.message_chat(message_id)));

create function public.messages_before_write()
returns trigger language plpgsql set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    new.created_at := now();
    new.edited_at := null;
    new.deleted_at := null;
    if new.reply_to is not null
       and not exists (select 1 from public.messages where id = new.reply_to and chat_id = new.chat_id) then
      new.reply_to := null;   -- can only reply inside the same chat
    end if;
  else
    if old.deleted_at is not null then
      return old;   -- a deleted message stays deleted
    end if;
    -- only the text, or deleting, may change
    new.chat_id := old.chat_id; new.sender_id := old.sender_id; new.created_at := old.created_at;
    new.reply_to := old.reply_to; new.image_url := old.image_url;
    if new.deleted_at is not null then
      new.body := ''; new.image_url := null; new.deleted_at := coalesce(old.deleted_at, now());
    elsif new.body is distinct from old.body then
      new.edited_at := now();
    end if;
  end if;
  return new;
end;
$$;
create trigger messages_before_write before insert or update on public.messages
  for each row execute function public.messages_before_write();

-- After a new message: move the chat to the top, mark it seen by the
-- sender, and notify anyone @mentioned in a group.
create function public.messages_after_insert()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_kind text;
  v_user uuid;
begin
  update public.chats set last_message_at = new.created_at where id = new.chat_id returning kind into v_kind;
  update public.chat_members set last_read_id = new.id where chat_id = new.chat_id and profile_id = new.sender_id;
  -- a hidden one-to-one chat comes back to the top when a new message arrives
  update public.chat_members set hidden = false where chat_id = new.chat_id and hidden;
  if v_kind = 'group' and new.body ~ '@[A-Za-z0-9]' then
    for v_user in
      select m.profile_id from public.chat_members m
      join public.profiles p on p.id = m.profile_id
      where m.chat_id = new.chat_id
        and p.username in (select lower(x[1]) from regexp_matches(new.body, '@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])', 'g') as x)
    loop
      perform public.notify(v_user, new.sender_id, 'mention', null, new.chat_id);
    end loop;
  end if;
  return null;
end;
$$;
create trigger messages_after_insert after insert on public.messages
  for each row execute function public.messages_after_insert();

-- Start (or reopen) a one-to-one chat with someone. Returns the chat id.
create function public.start_direct_chat(p_other uuid)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_me  uuid := public.me();
  v_key text;
  v_id  uuid;
begin
  if public.is_banned() then raise exception 'banned'; end if;
  v_key := least(v_me::text, p_other::text) || ':' || greatest(v_me::text, p_other::text);
  select id into v_id from public.chats where direct_key = v_key;
  if v_id is not null then
    update public.chat_members set hidden = false where chat_id = v_id and profile_id = v_me;
    return v_id;
  end if;
  if not public.can_reach(v_me, p_other) then
    raise exception 'not_allowed';
  end if;
  insert into public.chats (kind, direct_key, created_by) values ('direct', v_key, v_me) returning id into v_id;
  insert into public.chat_members (chat_id, profile_id) values (v_id, v_me), (v_id, p_other);
  return v_id;
end;
$$;

-- New group with you as admin. You can add friends, people who accept
-- messages from everyone, and bots.
create function public.create_group(p_name text, p_members uuid[])
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_id uuid;
  v_p  uuid;
begin
  if public.is_banned() then raise exception 'banned'; end if;
  if char_length(trim(coalesce(p_name, ''))) = 0 then raise exception 'name_required'; end if;
  if coalesce(array_length(p_members, 1), 0) > 99 then raise exception 'too_many'; end if;
  insert into public.chats (kind, name, created_by) values ('group', left(trim(p_name), 60), v_me) returning id into v_id;
  insert into public.chat_members (chat_id, profile_id, role) values (v_id, v_me, 'admin');
  foreach v_p in array coalesce(p_members, '{}') loop
    if public.can_reach(v_me, v_p) then
      insert into public.chat_members (chat_id, profile_id) values (v_id, v_p) on conflict do nothing;
    end if;
  end loop;
  return v_id;
end;
$$;

-- Is the profile in use an admin of this group (and not banned)?
create function public.is_group_admin(c uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select not public.is_banned() and exists (
    select 1 from public.chat_members m join public.chats ch on ch.id = m.chat_id
    where m.chat_id = c and ch.kind = 'group' and m.role = 'admin' and m.profile_id = public.me()
  );
$$;

create function public.add_group_member(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if (select count(*) from public.chat_members where chat_id = p_chat) >= 100 then raise exception 'too_many'; end if;
  if not public.can_reach(public.me(), p_profile) then raise exception 'not_allowed'; end if;
  insert into public.chat_members (chat_id, profile_id) values (p_chat, p_profile) on conflict do nothing;
end;
$$;

create function public.remove_group_member(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_profile = public.me() then raise exception 'use leave instead'; end if;
  delete from public.chat_members where chat_id = p_chat and profile_id = p_profile;
end;
$$;

create function public.set_group_admin(p_chat uuid, p_profile uuid, p_admin boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_profile = public.me() and not p_admin then raise exception 'a group always keeps an admin'; end if;
  update public.chat_members set role = case when p_admin then 'admin' else 'member' end
   where chat_id = p_chat and profile_id = p_profile;
end;
$$;

create function public.rename_group(p_chat uuid, p_name text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  update public.chats set name = left(trim(p_name), 60) where id = p_chat and kind = 'group';
end;
$$;

-- Leave a group, or hide a one-to-one chat from your list (it comes
-- back when a new message arrives). An empty group is deleted.
create function public.leave_chat(p_chat uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = public.me()) then
    return;
  end if;
  if (select kind from public.chats where id = p_chat) = 'direct' then
    update public.chat_members set hidden = true where chat_id = p_chat and profile_id = public.me();
    return;
  end if;
  delete from public.chat_members where chat_id = p_chat and profile_id = public.me();
  if not exists (select 1 from public.chat_members where chat_id = p_chat) then
    delete from public.chats where id = p_chat;
  elsif not exists (select 1 from public.chat_members where chat_id = p_chat and role = 'admin') then
    -- the last admin left: the longest-standing member becomes admin
    update public.chat_members set role = 'admin'
     where chat_id = p_chat
       and profile_id = (select profile_id from public.chat_members where chat_id = p_chat order by joined_at limit 1);
  end if;
end;
$$;

-- Group chats always keep an admin, even when the admin's account is deleted.
create function public.chat_keep_admin()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.role = 'admin'
     and not exists (select 1 from public.chat_members where chat_id = old.chat_id and role = 'admin') then
    update public.chat_members set role = 'admin'
     where id = (select id from public.chat_members where chat_id = old.chat_id order by joined_at limit 1);
  end if;
  return null;
end;
$$;
create trigger chat_keep_admin after delete on public.chat_members
  for each row execute function public.chat_keep_admin();

-- Your chat list for the profile in use, newest first, with unread counts.
create function public.my_chats()
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint
)
language sql stable security definer set search_path = public as $$
  select ch.id, ch.kind, ch.name, ch.avatar_url, ch.last_message_at,
         op.id, op.username, op.display_name, op.avatar_url, op.is_bot, op.verified,
         lm.body, lm.sender_id, lm.image_url is not null,
         (select count(*) from public.messages x
           where x.chat_id = ch.id and x.id > mine.last_read_id and x.sender_id is distinct from mine.profile_id),
         (select count(*) from public.chat_members y where y.chat_id = ch.id)
  from public.chat_members mine
  join public.chats ch on ch.id = mine.chat_id
  left join lateral (
    select p.* from public.chat_members o join public.profiles p on p.id = o.profile_id
    where ch.kind = 'direct' and o.chat_id = ch.id and o.profile_id <> mine.profile_id limit 1
  ) op on true
  left join lateral (
    select m.body, m.sender_id, m.image_url from public.messages m
    where m.chat_id = ch.id and m.deleted_at is null order by m.id desc limit 1
  ) lm on true
  where mine.profile_id = public.me() and not mine.hidden
  order by ch.last_message_at desc;
$$;

revoke execute on function public.in_chat(uuid), public.message_chat(bigint), public.can_reach(uuid, uuid),
  public.can_send(uuid, uuid), public.start_direct_chat(uuid), public.create_group(text, uuid[]),
  public.is_group_admin(uuid), public.add_group_member(uuid, uuid), public.remove_group_member(uuid, uuid),
  public.set_group_admin(uuid, uuid, boolean), public.rename_group(uuid, text), public.leave_chat(uuid),
  public.my_chats() from public, anon;
grant execute on function public.in_chat(uuid), public.message_chat(bigint), public.can_reach(uuid, uuid),
  public.can_send(uuid, uuid), public.start_direct_chat(uuid), public.create_group(text, uuid[]),
  public.is_group_admin(uuid), public.add_group_member(uuid, uuid), public.remove_group_member(uuid, uuid),
  public.set_group_admin(uuid, uuid, boolean), public.rename_group(uuid, text), public.leave_chat(uuid),
  public.my_chats() to authenticated;


-- ------------------------------------------------------------
-- 9. Verification (blue tick) and admin tools
-- ------------------------------------------------------------

alter table public.verification_requests enable row level security;
alter table public.banned_accounts       enable row level security;

create policy "see own or all as admin" on public.verification_requests for select to authenticated
  using (public.owns(profile_id) or public.is_admin());
create policy "ask for verification" on public.verification_requests for insert to authenticated
  with check (public.owns(profile_id) and status = 'pending' and not public.is_banned());
revoke update, delete on public.verification_requests from anon, authenticated;

create policy "admins see bans" on public.banned_accounts for select to authenticated
  using (public.is_admin() or owner_id = auth.uid());
revoke insert, update, delete on public.banned_accounts from anon, authenticated;

-- Which account owns a profile or a bot.
create function public.owner_of(p uuid)
returns uuid language plpgsql stable security definer set search_path = public as $$
begin
  return coalesce((select owner_id from public.profile_owners where profile_id = p),
                  (select owner_id from public.bots where profile_id = p),
                  (select owner_id from public.page_admins where page_id = p and role = 'owner' limit 1));
end;
$$;

create function public.review_verification(p_request bigint, p_approve boolean)
returns void language plpgsql security definer set search_path = public as $$
declare
  r public.verification_requests;
begin
  if not public.is_admin() then raise exception 'admins only'; end if;
  update public.verification_requests
     set status = case when p_approve then 'approved' else 'declined' end, reviewed_at = now()
   where id = p_request and status = 'pending'
  returning * into r;
  if r.id is null then raise exception 'not found'; end if;
  if p_approve then
    update public.profiles set verified = r.kind where id = r.profile_id;
    perform public.notify(r.profile_id, public.me(), 'verified', null);
  end if;
end;
$$;

-- Give, change or remove a tick directly (p_kind null removes it).
create function public.set_verified(p_profile uuid, p_kind text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'admins only'; end if;
  update public.profiles set verified = p_kind where id = p_profile;
end;
$$;

create function public.ban_profile_owner(p_profile uuid, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_owner uuid := public.owner_of(p_profile);
begin
  if not public.is_admin() then raise exception 'admins only'; end if;
  if v_owner is null or v_owner = auth.uid() then raise exception 'cannot ban this account'; end if;
  insert into public.banned_accounts (owner_id, reason) values (v_owner, left(coalesce(p_reason, ''), 300))
  on conflict (owner_id) do update set reason = excluded.reason;
end;
$$;

create function public.unban_profile_owner(p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'admins only'; end if;
  delete from public.banned_accounts where owner_id = public.owner_of(p_profile);
end;
$$;

-- Admins only: remove a reported chat message for everyone.
create function public.admin_remove_message(p_message bigint)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'admins only'; end if;
  if not exists (select 1 from public.reports where message_id = p_message) then
    raise exception 'only reported messages';
  end if;
  update public.messages set deleted_at = now() where id = p_message;
end;
$$;

-- Admins only: is this profile's owner banned?
create function public.profile_is_banned(p_profile uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select public.is_admin() and exists (select 1 from public.banned_accounts where owner_id = public.owner_of(p_profile));
$$;

revoke execute on function public.owner_of(uuid) from public, anon, authenticated;
revoke execute on function public.review_verification(bigint, boolean), public.set_verified(uuid, text),
  public.ban_profile_owner(uuid, text), public.unban_profile_owner(uuid), public.profile_is_banned(uuid),
  public.admin_remove_message(bigint) from public, anon;
grant execute on function public.review_verification(bigint, boolean), public.set_verified(uuid, text),
  public.ban_profile_owner(uuid, text), public.unban_profile_owner(uuid), public.profile_is_banned(uuid),
  public.admin_remove_message(bigint) to authenticated;


-- ------------------------------------------------------------
-- 10. Logged-in devices
-- ------------------------------------------------------------
-- Supabase keeps one row per logged-in device in auth.sessions.

create function public.my_sessions()
returns table (id uuid, created_at timestamptz, last_active timestamptz, user_agent text, ip text, current boolean)
language sql stable security definer set search_path = public, auth as $$
  -- read through JSON so it works whichever optional columns this Supabase version has
  select s.id, s.created_at,
         coalesce((to_jsonb(s) ->> 'refreshed_at')::timestamptz, (to_jsonb(s) ->> 'updated_at')::timestamptz, s.created_at),
         to_jsonb(s) ->> 'user_agent',
         split_part(to_jsonb(s) ->> 'ip', '/', 1),
         s.id::text = coalesce(auth.jwt() ->> 'session_id', '')
    from auth.sessions s
   where s.user_id = auth.uid()
   order by 3 desc;
$$;

-- Logs one device out (it can't refresh its login any more).
create function public.end_session(p_session uuid)
returns void language sql security definer set search_path = public, auth as $$
  delete from auth.sessions where id = p_session and user_id = auth.uid();
$$;

revoke execute on function public.my_sessions(), public.end_session(uuid) from public, anon;
grant execute on function public.my_sessions(), public.end_session(uuid) to authenticated;


-- ------------------------------------------------------------
-- 11. Bots
-- ------------------------------------------------------------
-- A bot is a profile run by a program. Its developer gets a secret key;
-- the program calls the bot_* functions below with that key.
-- Chatting needs no approval. Posting and reading the feed need an admin's approval.
-- Bots can't start chats: people message them or add them to groups.

create table public.bots (
  profile_id   uuid primary key references public.profiles (id) on delete cascade,
  owner_id     uuid not null references auth.users (id) on delete cascade,
  key_hash     text not null,
  can_post     text not null default 'no' check (can_post in ('no', 'requested', 'yes', 'declined')),
  can_read     text not null default 'no' check (can_read in ('no', 'requested', 'yes', 'declined')),
  request_note text not null default '' check (char_length(request_note) <= 500),
  created_at   timestamptz not null default now()
);
create index bots_owner_idx on public.bots (owner_id);

alter table public.bots enable row level security;
create policy "developers see own bots, admins all" on public.bots for select to authenticated
  using (owner_id = auth.uid() or public.is_admin());
revoke insert, update, delete on public.bots from anon, authenticated;
-- The scrambled key is never readable.
revoke select on public.bots from anon, authenticated;
grant select (profile_id, owner_id, can_post, can_read, request_note, created_at) on public.bots to authenticated;

create function public.hash_key(k text)
returns text language sql immutable as $$
  select encode(sha256(convert_to(k, 'UTF8')), 'hex');
$$;

create function public.new_bot_key()
returns text language sql volatile as $$
  select 'porchbot_' || replace(gen_random_uuid()::text || gen_random_uuid()::text, '-', '');
$$;

-- Create a bot. Usernames must end in "bot". Up to 3 per account.
-- Returns the secret key. It is shown once; only a scrambled copy is kept.
create function public.create_bot(p_username text, p_display_name text)
returns json language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(p_username));
  v_id uuid;
  v_key text := public.new_bot_key();
begin
  if auth.uid() is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if (select count(*) from public.bots where owner_id = auth.uid()) >= 3 then raise exception 'limit'; end if;
  if not public.valid_username(v_username) or v_username !~ 'bot$' then raise exception 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v_username) then raise exception 'taken'; end if;
  insert into public.profiles (username, display_name, is_bot, status_visibility)
  values (v_username, coalesce(nullif(left(trim(p_display_name), 40), ''), v_username), true, 'everyone')
  returning id into v_id;
  insert into public.bots (profile_id, owner_id, key_hash) values (v_id, auth.uid(), public.hash_key(v_key));
  return json_build_object('profile_id', v_id, 'key', v_key);
end;
$$;

create function public.my_bot(p_bot uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.bots where profile_id = p_bot and owner_id = auth.uid());
$$;

create function public.new_bot_secret(p_bot uuid)
returns text language plpgsql security definer set search_path = public as $$
declare
  v_key text := public.new_bot_key();
begin
  if not public.my_bot(p_bot) then raise exception 'not your bot'; end if;
  update public.bots set key_hash = public.hash_key(v_key) where profile_id = p_bot;
  return v_key;
end;
$$;

create function public.update_bot(p_bot uuid, p_display_name text, p_bio text, p_avatar_url text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.my_bot(p_bot) then raise exception 'not your bot'; end if;
  update public.profiles
     set display_name = coalesce(nullif(left(trim(p_display_name), 40), ''), display_name),
         bio = left(coalesce(p_bio, ''), 160),
         avatar_url = coalesce(p_avatar_url, avatar_url)
   where id = p_bot;
end;
$$;

create function public.delete_bot(p_bot uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.my_bot(p_bot) then raise exception 'not your bot'; end if;
  delete from public.profiles where id = p_bot;
end;
$$;

-- Ask an admin to let a bot post ('post') or read the feed ('read').
create function public.request_bot_access(p_bot uuid, p_what text, p_note text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.my_bot(p_bot) then raise exception 'not your bot'; end if;
  if p_what = 'post' then
    update public.bots set can_post = 'requested', request_note = left(coalesce(p_note, ''), 500)
     where profile_id = p_bot and can_post <> 'yes';
  elsif p_what = 'read' then
    update public.bots set can_read = 'requested', request_note = left(coalesce(p_note, ''), 500)
     where profile_id = p_bot and can_read <> 'yes';
  else
    raise exception 'unknown permission';
  end if;
end;
$$;

create function public.review_bot_access(p_bot uuid, p_what text, p_approve boolean)
returns void language plpgsql security definer set search_path = public as $$
declare
  v text := case when p_approve then 'yes' else 'declined' end;
begin
  if not public.is_admin() then raise exception 'admins only'; end if;
  if p_what = 'post' then update public.bots set can_post = v where profile_id = p_bot;
  elsif p_what = 'read' then update public.bots set can_read = v where profile_id = p_bot;
  else raise exception 'unknown permission';
  end if;
end;
$$;

revoke execute on function public.hash_key(text), public.new_bot_key(), public.my_bot(uuid) from public, anon, authenticated;
revoke execute on function public.create_bot(text, text), public.new_bot_secret(uuid), public.update_bot(uuid, text, text, text),
  public.delete_bot(uuid), public.request_bot_access(uuid, text, text), public.review_bot_access(uuid, text, boolean)
  from public, anon;
grant execute on function public.create_bot(text, text), public.new_bot_secret(uuid), public.update_bot(uuid, text, text, text),
  public.delete_bot(uuid), public.request_bot_access(uuid, text, text), public.review_bot_access(uuid, text, boolean)
  to authenticated;

-- ----- The bot API: called by bot programs with their secret key -----

-- Checks the key and returns the bot's profile id.
create function public.bot_from_key(p_key text)
returns uuid language plpgsql stable security definer set search_path = public as $$
declare
  v_id uuid;
  v_owner uuid;
begin
  select profile_id, owner_id into v_id, v_owner from public.bots where key_hash = public.hash_key(coalesce(p_key, ''));
  if v_id is null then raise exception 'invalid bot key'; end if;
  if exists (select 1 from public.banned_accounts where owner_id = v_owner) then raise exception 'banned'; end if;
  return v_id;
end;
$$;
revoke execute on function public.bot_from_key(text) from public, anon, authenticated;

create function public.bot_get_me(p_key text)
returns json language plpgsql stable security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
begin
  return (select json_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name,
                                   'can_post', b.can_post, 'can_read', b.can_read)
            from public.profiles p join public.bots b on b.profile_id = p.id where p.id = v_bot);
end;
$$;

-- New messages in the bot's chats since a message id (use 0 the first time).
create function public.bot_get_updates(p_key text, p_after bigint default 0, p_limit int default 50)
returns json language plpgsql stable security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
  v_name text := (select username from public.profiles where id = v_bot);
begin
  return coalesce((
    select json_agg(row_to_json(u) order by u.id) from (
      select m.id, m.chat_id, ch.kind as chat_kind, ch.name as chat_name,
             m.sender_id, p.username as sender_username, p.display_name as sender_name,
             m.body, m.reply_to, m.created_at,
             (ch.kind = 'direct' or m.body ilike '%@' || v_name || '%') as for_bot
        from public.messages m
        join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = v_bot
        join public.chats ch on ch.id = m.chat_id
        left join public.profiles p on p.id = m.sender_id
       where m.id > coalesce(p_after, 0)
         and m.sender_id is distinct from v_bot
         and m.deleted_at is null
         and m.created_at >= cm.joined_at
       order by m.id
       limit least(greatest(coalesce(p_limit, 50), 1), 100)
    ) u), '[]'::json);
end;
$$;

create function public.bot_send_message(p_key text, p_chat uuid, p_body text, p_reply_to bigint default null)
returns bigint language plpgsql security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
  v_id bigint;
begin
  if not public.can_send(p_chat, v_bot) then raise exception 'bot is not in this chat'; end if;
  if (select count(*) from public.messages where sender_id = v_bot and created_at > now() - interval '1 minute') >= 30 then
    raise exception 'slow down: at most 30 messages a minute';
  end if;
  insert into public.messages (chat_id, sender_id, body, reply_to)
  values (p_chat, v_bot, left(coalesce(p_body, ''), 4000), p_reply_to)
  returning id into v_id;
  return v_id;
end;
$$;

create function public.bot_list_chats(p_key text)
returns json language plpgsql stable security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
begin
  return coalesce((
    select json_agg(json_build_object('chat_id', ch.id, 'kind', ch.kind, 'name', ch.name,
                                      'members', (select count(*) from public.chat_members x where x.chat_id = ch.id)))
      from public.chats ch join public.chat_members m on m.chat_id = ch.id and m.profile_id = v_bot), '[]'::json);
end;
$$;

-- Needs approval: post on the bot's profile.
create function public.bot_create_post(p_key text, p_body text)
returns bigint language plpgsql security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
  v_id bigint;
begin
  if (select can_post from public.bots where profile_id = v_bot) <> 'yes' then
    raise exception 'posting needs approval: ask in Settings > Developer';
  end if;
  if (select count(*) from public.posts where author_id = v_bot and created_at > now() - interval '1 hour') >= 10 then
    raise exception 'slow down: at most 10 posts an hour';
  end if;
  insert into public.posts (author_id, body) values (v_bot, left(coalesce(p_body, ''), 280)) returning id into v_id;
  return v_id;
end;
$$;

-- Needs approval: read the newest public posts.
create function public.bot_get_feed(p_key text, p_limit int default 20)
returns json language plpgsql stable security definer set search_path = public as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
begin
  if (select can_read from public.bots where profile_id = v_bot) <> 'yes' then
    raise exception 'reading the feed needs approval: ask in Settings > Developer';
  end if;
  return coalesce((
    select json_agg(row_to_json(f)) from (
      select po.id, pr.username as author, po.body, po.image_url, po.created_at
        from public.posts po join public.profiles pr on pr.id = po.author_id
       where po.audience = 'public' and po.community_id is null and not public.blocked_either(v_bot, po.author_id)
       order by po.created_at desc
       limit least(greatest(coalesce(p_limit, 20), 1), 50)
    ) f), '[]'::json);
end;
$$;

revoke execute on function public.bot_get_me(text), public.bot_get_updates(text, bigint, int),
  public.bot_send_message(text, uuid, text, bigint), public.bot_list_chats(text),
  public.bot_create_post(text, text), public.bot_get_feed(text, int) from public;
grant execute on function public.bot_get_me(text), public.bot_get_updates(text, bigint, int),
  public.bot_send_message(text, uuid, text, bigint), public.bot_list_chats(text),
  public.bot_create_post(text, text), public.bot_get_feed(text, int) to anon, authenticated;


-- ------------------------------------------------------------
-- 11b. Pages (like Facebook Pages)
-- ------------------------------------------------------------
-- A page is a profile that people follow (no friend requests). Its admins
-- switch into it, like switching profile, to post and reply as the page.

alter table public.page_admins enable row level security;
create policy "see your own page roles" on public.page_admins for select to authenticated
  using (owner_id = auth.uid() or public.is_admin());
revoke insert, update, delete on public.page_admins from anon, authenticated;

-- Create a page. Up to 5 pages per account. Returns the page id.
create function public.create_page(p_username text, p_name text, p_category text)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(p_username));
  v_id uuid;
begin
  if auth.uid() is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if (select count(*) from public.page_admins where owner_id = auth.uid() and role = 'owner') >= 5 then
    raise exception 'limit';
  end if;
  if not public.valid_username(v_username) or v_username ~ 'bot$' then raise exception 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v_username) then raise exception 'taken'; end if;
  insert into public.profiles (username, display_name, is_page, page_category, status_visibility)
  values (v_username, coalesce(nullif(left(trim(p_name), 40), ''), v_username), true, left(coalesce(p_category, ''), 40), 'nobody')
  returning id into v_id;
  insert into public.page_admins (page_id, owner_id, added_via, role) values (v_id, auth.uid(), public.me(), 'owner');
  return v_id;
end;
$$;

-- The page's owner adds someone (by one of their profiles) as an admin.
create function public.add_page_admin(p_page uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_owner uuid;
begin
  if not exists (select 1 from public.page_admins where page_id = p_page and owner_id = auth.uid() and role = 'owner') then
    raise exception 'only the page owner can add admins';
  end if;
  if public.is_banned() then raise exception 'banned'; end if;
  select owner_id into v_owner from public.profile_owners where profile_id = p_profile;   -- people only, not bots or pages
  if v_owner is null then raise exception 'not a person'; end if;
  if not public.are_friends(public.me(), p_profile) and not exists (
       select 1 from public.profile_owners o where o.owner_id = auth.uid() and public.are_friends(o.profile_id, p_profile)) then
    raise exception 'you can only add friends as admins';
  end if;
  insert into public.page_admins (page_id, owner_id, added_via) values (p_page, v_owner, p_profile)
  on conflict (page_id, owner_id) do nothing;
  perform public.notify(p_profile, p_page, 'page_admin', null);
end;
$$;

create function public.remove_page_admin(p_page uuid, p_admin_row bigint)
returns void language plpgsql security definer set search_path = public as $$
begin
  -- owners remove admins; any admin can remove themselves
  delete from public.page_admins
   where id = p_admin_row and page_id = p_page and role <> 'owner'
     and (owner_id = auth.uid()
          or exists (select 1 from public.page_admins where page_id = p_page and owner_id = auth.uid() and role = 'owner'));
end;
$$;

create function public.delete_page(p_page uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.page_admins where page_id = p_page and owner_id = auth.uid() and role = 'owner') then
    raise exception 'only the page owner can delete it';
  end if;
  delete from public.profiles where id = p_page and is_page;
end;
$$;

-- Who runs a page, for its admins: the profile each admin was added as,
-- never their account id.
create function public.page_admin_list(p_page uuid)
returns table (id bigint, role text, username text, display_name text, is_me boolean)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.owns(p_page) then raise exception 'page admins only'; end if;
  return query
    select a.id, a.role, p.username, p.display_name, a.owner_id = auth.uid()
      from public.page_admins a left join public.profiles p on p.id = a.added_via
     where a.page_id = p_page
     order by a.created_at;
end;
$$;

-- Pages you manage, for the profile switcher.
create function public.my_pages()
returns table (id uuid, username text, display_name text, avatar_url text, page_category text, role text)
language sql stable security definer set search_path = public as $$
  select p.id, p.username, p.display_name, p.avatar_url, p.page_category, a.role
    from public.page_admins a join public.profiles p on p.id = a.page_id
   where a.owner_id = auth.uid()
   order by p.display_name;
$$;

revoke execute on function public.create_page(text, text, text), public.add_page_admin(uuid, uuid),
  public.remove_page_admin(uuid, bigint), public.delete_page(uuid), public.my_pages(),
  public.page_admin_list(uuid) from public, anon;
grant execute on function public.create_page(text, text, text), public.add_page_admin(uuid, uuid),
  public.remove_page_admin(uuid, bigint), public.delete_page(uuid), public.my_pages(),
  public.page_admin_list(uuid) to authenticated;


-- ------------------------------------------------------------
-- 11c. Groups
-- ------------------------------------------------------------
-- Public groups: anyone can see posts and join. Private groups: anyone can
-- find the name, but only members see posts; joining needs approval.

alter table public.communities       enable row level security;
alter table public.community_members enable row level security;

create policy "groups can be found" on public.communities for select to authenticated using (true);
revoke insert, update, delete on public.communities from anon, authenticated;

create policy "see group members" on public.community_members for select to authenticated
  using (public.owns(profile_id)
         or public.community_role(community_id) in ('admin', 'moderator')
         or (status = 'member' and public.can_see_community(community_id)));
revoke insert, update, delete on public.community_members from anon, authenticated;

create function public.create_community(p_slug text, p_name text, p_description text, p_privacy text)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_id uuid;
begin
  if auth.uid() is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if public.is_page(public.me()) then raise exception 'switch to your profile to create a group'; end if;
  if (select count(*) from public.communities where created_by in (
        select profile_id from public.profile_owners where owner_id = auth.uid())) >= 10 then
    raise exception 'limit';
  end if;
  if exists (select 1 from public.communities where slug = lower(trim(p_slug))) then raise exception 'taken'; end if;
  insert into public.communities (slug, name, description, privacy, created_by)
  values (lower(trim(p_slug)), trim(p_name), left(coalesce(p_description, ''), 500),
          case when p_privacy = 'private' then 'private' else 'public' end, public.me())
  returning id into v_id;
  insert into public.community_members (community_id, profile_id, role) values (v_id, public.me(), 'admin');
  return v_id;
end;
$$;

create function public.update_community(p_id uuid, p_name text, p_description text, p_privacy text, p_cover_url text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.community_role(p_id) is distinct from 'admin' or public.is_banned() then raise exception 'group admins only'; end if;
  update public.communities
     set name = coalesce(nullif(trim(p_name), ''), name),
         description = left(coalesce(p_description, description), 500),
         privacy = case when p_privacy in ('public', 'private') then p_privacy else privacy end,
         cover_url = coalesce(p_cover_url, cover_url)
   where id = p_id;
end;
$$;

-- Join: straight in for public groups, a request for private ones.
create function public.join_community(p_id uuid)
returns text language plpgsql security definer set search_path = public as $$
declare
  v_privacy text := (select privacy from public.communities where id = p_id);
  v_status text;
begin
  if v_privacy is null then raise exception 'not found'; end if;
  if public.is_banned() then raise exception 'banned'; end if;
  v_status := case when v_privacy = 'public' then 'member' else 'requested' end;
  insert into public.community_members (community_id, profile_id, status) values (p_id, public.me(), v_status)
  on conflict (community_id, profile_id) do nothing;
  return (select status from public.community_members where community_id = p_id and profile_id = public.me());
end;
$$;

create function public.leave_community(p_id uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.community_role(p_id) = 'admin'
     and (select count(*) from public.community_members where community_id = p_id and role = 'admin' and status = 'member') = 1
     and (select count(*) from public.community_members where community_id = p_id and status = 'member') > 1 then
    raise exception 'make someone else admin before leaving';
  end if;
  delete from public.community_members where community_id = p_id and profile_id = public.me();
  if not exists (select 1 from public.community_members where community_id = p_id and status = 'member') then
    delete from public.communities where id = p_id;   -- last member left
  end if;
end;
$$;

create function public.approve_member(p_id uuid, p_profile uuid, p_approve boolean)
returns void language plpgsql security definer set search_path = public as $$
begin
  if coalesce(public.community_role(p_id), '') not in ('admin', 'moderator') or public.is_banned() then raise exception 'group moderators only'; end if;
  if p_approve then
    update public.community_members set status = 'member', joined_at = now()
     where community_id = p_id and profile_id = p_profile and status = 'requested';
    if found then perform public.notify(p_profile, public.me(), 'group_approved', null); end if;
  else
    delete from public.community_members where community_id = p_id and profile_id = p_profile and status = 'requested';
  end if;
end;
$$;

-- Admins and moderators remove members (moderators can't remove admins or moderators).
create function public.remove_member(p_id uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_mine text := public.community_role(p_id);
  v_theirs text := (select role from public.community_members where community_id = p_id and profile_id = p_profile);
begin
  if coalesce(v_mine, '') not in ('admin', 'moderator') or public.is_banned() then raise exception 'group moderators only'; end if;
  if p_profile = public.me() then raise exception 'use leave instead'; end if;
  if v_mine = 'moderator' and v_theirs in ('admin', 'moderator') then raise exception 'moderators can only remove members'; end if;
  delete from public.community_members where community_id = p_id and profile_id = p_profile;
end;
$$;

create function public.set_member_role(p_id uuid, p_profile uuid, p_role text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.community_role(p_id) is distinct from 'admin' or public.is_banned() then raise exception 'group admins only'; end if;
  if p_role not in ('admin', 'moderator', 'member') then raise exception 'bad role'; end if;
  if p_profile = public.me() and p_role <> 'admin' then raise exception 'a group always keeps an admin'; end if;
  update public.community_members set role = p_role
   where community_id = p_id and profile_id = p_profile and status = 'member';
end;
$$;

-- Groups the profile in use belongs to (or asked to join), with counts.
create function public.community_keep_admin()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.role = 'admin' and old.status = 'member'
     and not exists (select 1 from public.community_members where community_id = old.community_id and role = 'admin' and status = 'member') then
    update public.community_members set role = 'admin'
     where id = (select id from public.community_members
                  where community_id = old.community_id and status = 'member' order by joined_at limit 1);
  end if;
  return null;
end;
$$;
create trigger community_keep_admin after delete on public.community_members
  for each row execute function public.community_keep_admin();

create function public.my_communities()
returns table (id uuid, slug text, name text, privacy text, cover_url text, role text, status text, members bigint)
language sql stable security definer set search_path = public as $$
  select c.id, c.slug, c.name, c.privacy, c.cover_url, m.role, m.status,
         (select count(*) from public.community_members x where x.community_id = c.id and x.status = 'member')
    from public.community_members m join public.communities c on c.id = m.community_id
   where m.profile_id = public.me()
   order by c.name;
$$;

create function public.community_member_count(p_id uuid)
returns bigint language sql stable security definer set search_path = public as $$
  select count(*) from public.community_members where community_id = p_id and status = 'member';
$$;

revoke execute on function public.create_community(text, text, text, text), public.update_community(uuid, text, text, text, text),
  public.join_community(uuid), public.leave_community(uuid), public.approve_member(uuid, uuid, boolean),
  public.remove_member(uuid, uuid), public.set_member_role(uuid, uuid, text), public.my_communities(),
  public.community_member_count(uuid) from public, anon;
grant execute on function public.create_community(text, text, text, text), public.update_community(uuid, text, text, text, text),
  public.join_community(uuid), public.leave_community(uuid), public.approve_member(uuid, uuid, boolean),
  public.remove_member(uuid, uuid), public.set_member_role(uuid, uuid, text), public.my_communities(),
  public.community_member_count(uuid) to authenticated;


-- ------------------------------------------------------------
-- 12. Live updates
-- ------------------------------------------------------------

alter publication supabase_realtime
  add table public.posts, public.likes, public.comments, public.reposts, public.profiles,
            public.friendships, public.notifications, public.presence,
            public.chats, public.chat_members, public.messages, public.notes, public.follows, public.stories,
            public.community_members;


-- ------------------------------------------------------------
-- 13. Your first invite code
-- ------------------------------------------------------------
-- A random code, usable 5 times. It is shown in the results below
-- when you press Run. Make more codes later from the Admin page.

insert into public.invite_codes (code, uses_left)
values (upper(substr(md5(random()::text || clock_timestamp()::text), 1, 8)), 5);

select code as "Your first invite code" from public.invite_codes;


-- ------------------------------------------------------------
-- 14. Table access
-- ------------------------------------------------------------

-- Table access for signed-in people.
-- Newer Supabase projects no longer give the app access to new tables
-- automatically, so Porch grants it here. Row level security still decides
-- which rows each person can see or change, and the lines after the first
-- three take back the changes people must only make through functions.
grant usage on schema public to anon, authenticated;
grant select, insert, update, delete on all tables in schema public to authenticated;
grant usage, select on all sequences in schema public to authenticated;
revoke all on public.profile_badges from anon;
grant select on public.profile_badges to authenticated;
revoke insert, update, delete on public.profile_owners, public.account_settings from anon, authenticated;
revoke update on public.profiles from anon, authenticated;
grant update (username, display_name, bio, avatar_url, status, activity,
              status_visibility, share_app_activity, share_web_activity, message_privacy,
              cover_url, follow_privacy)
  on public.profiles to authenticated;
revoke update on public.friendships from anon, authenticated;
grant update (status) on public.friendships to authenticated;
revoke insert, update on public.notifications from anon, authenticated;
grant update (read) on public.notifications to authenticated;
revoke insert, update on public.profile_details from anon, authenticated;
grant insert (profile_id, visibility, current_city, hometown, places, work, education, hobbies, website,
              birthday, relationship_status) on public.profile_details to authenticated;
grant update (visibility, current_city, hometown, places, work, education, hobbies, website,
              birthday, relationship_status) on public.profile_details to authenticated;
revoke update on public.relationship_requests from anon, authenticated;
revoke update on public.follows from anon, authenticated;
revoke update on public.stories from anon, authenticated;
revoke update, delete on public.story_views from anon, authenticated;
revoke insert, update, delete on public.chats, public.chat_members from anon, authenticated;
grant update (last_read_id) on public.chat_members to authenticated;
revoke update, delete on public.messages from anon, authenticated;
grant update (body, deleted_at) on public.messages to authenticated;
revoke update, delete on public.verification_requests from anon, authenticated;
revoke insert, update, delete on public.banned_accounts from anon, authenticated;
revoke insert, update, delete on public.bots from anon, authenticated;
revoke select on public.bots from anon, authenticated;
grant select (profile_id, owner_id, can_post, can_read, request_note, created_at) on public.bots to authenticated;
revoke insert, update, delete on public.page_admins from anon, authenticated;
revoke insert, update, delete on public.communities from anon, authenticated;
revoke insert, update, delete on public.community_members from anon, authenticated;
