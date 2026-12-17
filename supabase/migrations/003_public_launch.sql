-- ============================================================
-- Porch 003: public launch
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- Safe to run more than once. Keeps every account, profile, post and message.
--
-- What it does, in plain words:
--   1. Anyone can sign up: invite codes are no longer needed (old codes are
--      kept in an archive table nobody can read from the app).
--   2. Spam protection: limits on how fast one account can post, comment,
--      message and send friend requests.
--   3. Friend requests go through one safe function, so double taps never
--      show a database error.
--   4. Staff roles (owner, admin, moderator, support) with permissions checked
--      by the database, and an audit log of every staff action.
--   5. Verification: request, status, decline reasons, notifications, and
--      admins can't approve their own requests.
--   6. Mentions (@username) in posts, comments and group chats, linked to
--      real profiles, with notifications.
--   7. Notification settings, and phone push tokens for the Android app.
--   8. Fast search across people, pages, groups and posts; a feed function
--      with For You / Following / Friends.
--   9. Experimental activity sharing (off unless you turn it on).
-- ============================================================

create extension if not exists pg_trgm with schema extensions;


-- ------------------------------------------------------------
-- 1. Public registration
-- ------------------------------------------------------------

-- Old invite codes are kept, renamed, and locked away.
do $$
begin
  if to_regclass('public.invite_codes') is not null and to_regclass('public.archived_invite_codes') is null then
    alter table public.invite_codes rename to archived_invite_codes;
  end if;
end $$;
do $$
begin
  if to_regclass('public.archived_invite_codes') is not null then
    execute 'drop policy if exists "admins manage invites" on public.archived_invite_codes';
    execute 'alter table public.archived_invite_codes enable row level security';
    execute 'revoke all on public.archived_invite_codes from anon, authenticated';
  end if;
end $$;
drop function if exists public.check_signup(text, text);

-- Runs when someone signs up: creates their main profile. The app checks the
-- username first (username_status); if it was taken in the meantime the
-- sign-up fails with "username_taken" and the app asks for another one.
create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(coalesce(new.raw_user_meta_data ->> 'username', '')));
  v_name     text := nullif(left(trim(coalesce(new.raw_user_meta_data ->> 'display_name', '')), 40), '');
  v_base     text;
  v_profile  uuid;
  i          int := 0;
begin
  if v_username = '' then
    -- No username given (should not happen from the apps): make one from the email.
    v_base := left(regexp_replace(lower(split_part(coalesce(new.email, ''), '@', 1)), '[^a-z0-9]', '', 'g'), 12);
    if char_length(v_base) < 3 then v_base := 'user'; end if;
    loop
      v_username := v_base || floor(random() * 90000 + 10000)::int::text;
      exit when public.valid_username(v_username) and v_username !~ 'bot$'
            and not exists (select 1 from public.profiles where username = v_username);
      i := i + 1;
      if i > 20 then raise exception 'username_taken'; end if;
    end loop;
  elsif not public.valid_username(v_username) or v_username ~ 'bot$' then
    raise exception 'bad_username';
  elsif exists (select 1 from public.profiles where username = v_username) then
    raise exception 'username_taken';
  end if;

  insert into public.profiles (username, display_name)
  values (v_username, coalesce(v_name, v_username))
  returning id into v_profile;
  insert into public.profile_owners (profile_id, owner_id, is_main) values (v_profile, new.id, true);
  insert into public.account_settings (owner_id, active_profile) values (new.id, v_profile)
  on conflict (owner_id) do update set active_profile = excluded.active_profile;
  return new;
end;
$$;
revoke execute on function public.handle_new_user() from public, anon, authenticated;


-- ------------------------------------------------------------
-- 2. Spam protection (rate limits)
-- ------------------------------------------------------------

-- Every profile and page the signed-in account can act as.
create or replace function public.my_profile_ids()
returns setof uuid language sql stable security definer set search_path = public as $$
  select profile_id from public.profile_owners where owner_id = auth.uid()
  union
  select page_id from public.page_admins where owner_id = auth.uid();
$$;
revoke execute on function public.my_profile_ids() from public, anon;
grant execute on function public.my_profile_ids() to authenticated;

-- Too many new rows from one account in a short time: refuse with "rate_limited".
-- Bots (which have no signed-in account) have their own limits in the bot_* functions.
create or replace function public.enforce_rate_limit()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_n int;
begin
  if auth.uid() is null then return new; end if;
  if tg_table_name = 'posts' then
    select count(*) into v_n from public.posts
     where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids());
    if v_n >= 30 then raise exception 'rate_limited' using hint = 'posts'; end if;
  elsif tg_table_name = 'comments' then
    select count(*) into v_n from public.comments
     where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids());
    if v_n >= 120 then raise exception 'rate_limited' using hint = 'comments'; end if;
  elsif tg_table_name = 'messages' then
    select count(*) into v_n from public.messages
     where created_at > now() - interval '1 minute' and sender_id in (select public.my_profile_ids());
    if v_n >= 40 then raise exception 'rate_limited' using hint = 'messages'; end if;
  elsif tg_table_name = 'friendships' then
    select count(*) into v_n from public.friendships
     where created_at > now() - interval '1 hour' and requester in (select public.my_profile_ids());
    if v_n >= 50 then raise exception 'rate_limited' using hint = 'friend requests'; end if;
  elsif tg_table_name = 'follows' then
    select count(*) into v_n from public.follows
     where created_at > now() - interval '1 hour' and follower in (select public.my_profile_ids());
    if v_n >= 100 then raise exception 'rate_limited' using hint = 'follows'; end if;
  elsif tg_table_name = 'reports' then
    select count(*) into v_n from public.reports
     where created_at > now() - interval '1 hour' and reporter in (select public.my_profile_ids());
    if v_n >= 30 then raise exception 'rate_limited' using hint = 'reports'; end if;
  end if;
  return new;
end;
$$;
revoke execute on function public.enforce_rate_limit() from public, anon, authenticated;

do $$
declare t text;
begin
  foreach t in array array['posts', 'comments', 'messages', 'friendships', 'follows', 'reports'] loop
    execute format('drop trigger if exists rate_limit on public.%I', t);
    execute format('create trigger rate_limit before insert on public.%I for each row execute function public.enforce_rate_limit()', t);
  end loop;
end $$;


-- ------------------------------------------------------------
-- 3. Bans can now be temporary (suspensions)
-- ------------------------------------------------------------

alter table public.banned_accounts add column if not exists until timestamptz;        -- null = permanent
alter table public.banned_accounts add column if not exists created_by uuid references auth.users (id) on delete set null;

create or replace function public.is_banned()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.banned_accounts
                  where owner_id = auth.uid() and (until is null or until > now()));
$$;

create or replace function public.owner_banned(p uuid)
returns boolean language plpgsql stable security definer set search_path = public as $$
begin
  return exists (select 1 from public.banned_accounts
                  where owner_id = public.owner_of(p) and (until is null or until > now()));
end;
$$;

create or replace function public.bot_from_key(p_key text)
returns uuid language plpgsql stable security definer set search_path = public as $$
declare
  v_id uuid;
  v_owner uuid;
begin
  select profile_id, owner_id into v_id, v_owner from public.bots where key_hash = public.hash_key(coalesce(p_key, ''));
  if v_id is null then raise exception 'invalid bot key'; end if;
  if exists (select 1 from public.banned_accounts where owner_id = v_owner and (until is null or until > now())) then
    raise exception 'banned';
  end if;
  return v_id;
end;
$$;
revoke execute on function public.bot_from_key(text) from public, anon, authenticated;

-- What the signed-in account's own ban looks like (for the banner in the apps).
create or replace function public.my_ban()
returns table (reason text, until timestamptz)
language sql stable security definer set search_path = public as $$
  select reason, until from public.banned_accounts
   where owner_id = auth.uid() and (until is null or until > now());
$$;
revoke execute on function public.my_ban() from public, anon;
grant execute on function public.my_ban() to authenticated;


-- ------------------------------------------------------------
-- 4. Staff roles, permissions and the audit log
-- ------------------------------------------------------------
-- Roles belong to ACCOUNTS (not profiles), like the old is_admin flag did.
--   owner     everything, including choosing admins. Only one owner.
--   admin     users, bans, verification, moderation, moderators and support.
--   moderator reports, removing posts/comments/reported messages, short suspensions.
--   support   looking people up and reading reports; can't change anything.
-- Group admins/moderators and page admins are separate and unaffected.

create table if not exists public.staff_roles (
  owner_id    uuid primary key references auth.users (id) on delete cascade,
  role        text not null check (role in ('owner', 'admin', 'moderator', 'support')),
  granted_by  uuid references auth.users (id) on delete set null,
  granted_at  timestamptz not null default now()
);
create unique index if not exists staff_roles_one_owner_idx on public.staff_roles ((true)) where role = 'owner';

create table if not exists public.audit_log (
  id             bigint generated always as identity primary key,
  actor_id       uuid references auth.users (id) on delete set null,
  actor_profile  uuid references public.profiles (id) on delete set null,
  actor_role     text,
  action         text not null,
  target_profile uuid references public.profiles (id) on delete set null,
  target_owner   uuid references auth.users (id) on delete set null,
  details        jsonb not null default '{}'::jsonb,
  result         text not null default 'ok',
  created_at     timestamptz not null default now()
);
create index if not exists audit_log_created_idx on public.audit_log (created_at desc);

-- Existing admins become staff. The admin who owns the founder profile (or,
-- failing that, the oldest admin account) becomes the owner.
insert into public.staff_roles (owner_id, role)
select distinct po.owner_id, 'admin'
  from public.profile_owners po join public.profiles p on p.id = po.profile_id
 where p.is_admin
on conflict (owner_id) do nothing;

do $$
declare v_owner uuid;
begin
  if not exists (select 1 from public.staff_roles where role = 'owner') then
    select s.owner_id into v_owner
      from public.staff_roles s
      join auth.users u on u.id = s.owner_id
     order by exists (select 1 from public.profile_owners po join public.profiles p on p.id = po.profile_id
                       where po.owner_id = s.owner_id and p.is_founder) desc,
              u.created_at
     limit 1;
    if v_owner is not null then
      update public.staff_roles set role = 'owner' where owner_id = v_owner;
    end if;
  end if;
end $$;

create or replace function public.staff_role()
returns text language sql stable security definer set search_path = public as $$
  select s.role from public.staff_roles s
   where s.owner_id = auth.uid()
     and not exists (select 1 from public.banned_accounts b
                      where b.owner_id = s.owner_id and (b.until is null or b.until > now()));
$$;

create or replace function public.staff_rank(p_role text)
returns int language sql immutable set search_path = public as $$
  select case p_role when 'owner' then 4 when 'admin' then 3 when 'moderator' then 2 when 'support' then 1 else 0 end;
$$;

-- The permission list. Change it here and both apps follow.
create or replace function public.role_permissions(p_role text)
returns text[] language sql immutable set search_path = public as $$
  select case p_role
    when 'owner' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'roles.manage_admins', 'verification.review', 'reports.view',
                            'reports.resolve', 'content.remove', 'bots.review', 'audit.view', 'platform.config']
    when 'admin' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'verification.review', 'reports.view', 'reports.resolve',
                            'content.remove', 'bots.review', 'audit.view']
    when 'moderator' then array['stats.view', 'users.view', 'users.suspend', 'roles.view', 'reports.view',
                                'reports.resolve', 'content.remove']
    when 'support' then array['stats.view', 'users.view', 'roles.view', 'reports.view']
    else array[]::text[] end;
$$;

create or replace function public.has_perm(p text)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce(p = any (public.role_permissions(public.staff_role())), false);
$$;

-- "Admin" now means the owner or admin role (used by the older rules that let
-- admins see everything except private chats).
create or replace function public.is_admin()
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce(public.staff_role() in ('owner', 'admin'), false);
$$;

create or replace function public.is_staff()
returns boolean language sql stable security definer set search_path = public as $$
  select public.staff_role() is not null;
$$;

-- For the apps: my role and what I may do (only for showing the right screens;
-- every action is checked again by the database).
create or replace function public.my_staff()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object('role', public.staff_role(), 'permissions', public.role_permissions(public.staff_role()));
$$;

-- Writes one line to the audit log. Only other database functions call it.
-- (Refused attempts raise an error, which also undoes any log line, so only
-- actions that happened are logged.)
create or replace function public.audit(p_action text, p_target uuid, p_details jsonb default '{}'::jsonb, p_result text default 'ok')
returns void language plpgsql security definer set search_path = public as $$
begin
  insert into public.audit_log (actor_id, actor_profile, actor_role, action, target_profile, target_owner, details, result)
  values (auth.uid(), public.me(), public.staff_role(), p_action, p_target,
          case when p_target is null then null else public.owner_of(p_target) end,
          coalesce(p_details, '{}'::jsonb), p_result);
end;
$$;

alter table public.staff_roles enable row level security;
alter table public.audit_log   enable row level security;
drop policy if exists "see own role, staff see staff" on public.staff_roles;
create policy "see own role, staff see staff" on public.staff_roles for select to authenticated
  using (owner_id = auth.uid() or public.has_perm('roles.view'));
drop policy if exists "auditors read the log" on public.audit_log;
create policy "auditors read the log" on public.audit_log for select to authenticated
  using (public.has_perm('audit.view'));

-- Give, change or take away a staff role. p_role null takes it away.
create or replace function public.set_staff_role(p_profile uuid, p_role text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_target uuid := (select owner_id from public.profile_owners where profile_id = p_profile);
  v_current text;
begin
  if v_target is null then raise exception 'not_a_person'; end if;
  if v_target = auth.uid() then raise exception 'cannot_change_own_role'; end if;
  if p_role is not null and p_role not in ('admin', 'moderator', 'support') then raise exception 'bad_role'; end if;
  select role into v_current from public.staff_roles where owner_id = v_target;
  if v_current = 'owner' then raise exception 'cannot_change_owner'; end if;
  if coalesce(p_role, '') = 'admin' or coalesce(v_current, '') = 'admin' then
    if not public.has_perm('roles.manage_admins') then
      raise exception 'not_allowed';
    end if;
  elsif not public.has_perm('roles.manage') then
    raise exception 'not_allowed';
  end if;
  if p_role is null then
    delete from public.staff_roles where owner_id = v_target;
  else
    insert into public.staff_roles (owner_id, role, granted_by) values (v_target, p_role, auth.uid())
    on conflict (owner_id) do update set role = excluded.role, granted_by = excluded.granted_by, granted_at = now();
  end if;
  perform public.audit('staff.role_changed', p_profile, jsonb_build_object('from', v_current, 'to', p_role));
end;
$$;

-- Staff list, shown by each person's main profile.
create or replace function public.staff_list()
returns table (profile_id uuid, username text, display_name text, avatar_url text, role text,
               granted_at timestamptz, granted_by_username text)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.has_perm('roles.view') then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, s.role, s.granted_at, gp.username
      from public.staff_roles s
      left join public.profile_owners po on po.owner_id = s.owner_id and po.is_main
      left join public.profiles p on p.id = po.profile_id
      left join public.profile_owners gpo on gpo.owner_id = s.granted_by and gpo.is_main
      left join public.profiles gp on gp.id = gpo.profile_id
     order by public.staff_rank(s.role) desc, s.granted_at;
end;
$$;

-- Real numbers for the admin overview.
create or replace function public.admin_overview()
returns json language plpgsql stable security definer set search_path = public, auth as $$
begin
  if not public.has_perm('stats.view') then raise exception 'not_allowed'; end if;
  return json_build_object(
    'accounts',          (select count(*) from auth.users),
    'new_accounts_7d',   (select count(*) from auth.users where created_at > now() - interval '7 days'),
    'active_7d',         (select count(*) from auth.users where last_sign_in_at > now() - interval '7 days'),
    'profiles',          (select count(*) from public.profiles where not is_bot and not is_page),
    'posts',             (select count(*) from public.posts),
    'posts_7d',          (select count(*) from public.posts where created_at > now() - interval '7 days'),
    'comments',          (select count(*) from public.comments),
    'groups',            (select count(*) from public.communities),
    'pages',             (select count(*) from public.profiles where is_page),
    'bots',              (select count(*) from public.profiles where is_bot),
    'open_reports',      (select count(*) from public.reports where not resolved),
    'pending_verification', (select count(*) from public.verification_requests where status = 'pending'),
    'banned',            (select count(*) from public.banned_accounts where until is null or until > now()),
    'staff',             (select count(*) from public.staff_roles)
  );
end;
$$;

-- User management: search profiles with their account details.
create or replace function public.admin_users(p_query text default '', p_filter text default 'all',
                                              p_limit int default 50, p_offset int default 0)
returns table (id uuid, username text, display_name text, avatar_url text, is_main boolean, is_bot boolean,
               is_page boolean, verified text, created_at timestamptz, account_created_at timestamptz,
               last_sign_in_at timestamptz, email text, role text, ban_state text, ban_until timestamptz,
               ban_reason text, post_count bigint, report_count bigint)
language plpgsql stable security definer set search_path = public, auth as $$
declare
  v_q text := '%' || replace(replace(replace(lower(trim(coalesce(p_query, ''))), '\', '\\'), '%', '\%'), '_', '\_') || '%';
  v_email boolean := public.has_perm('users.email');
begin
  if not public.has_perm('users.view') then raise exception 'not_allowed'; end if;
  return query
    with base as (
      select p.*, public.owner_of(p.id) as acct,
             (select po.is_main from public.profile_owners po where po.profile_id = p.id) as main
        from public.profiles p
    )
    select b.id, b.username, b.display_name, b.avatar_url, coalesce(b.main, false), b.is_bot, b.is_page,
           b.verified, b.created_at, u.created_at, u.last_sign_in_at,
           case when v_email then u.email::text else null end,
           s.role,
           case when ba.owner_id is null or (ba.until is not null and ba.until <= now()) then 'none'
                when ba.until is null then 'banned' else 'suspended' end,
           ba.until, ba.reason,
           (select count(*) from public.posts x where x.author_id = b.id),
           (select count(*) from public.reports r where r.reported_author = b.id)
      from base b
      left join auth.users u on u.id = b.acct
      left join public.staff_roles s on s.owner_id = b.acct
      left join public.banned_accounts ba on ba.owner_id = b.acct
     where (b.username like v_q or lower(b.display_name) like v_q
            or (v_email and lower(coalesce(u.email::text, '')) like v_q))
       and case p_filter
             when 'staff' then s.role is not null
             when 'banned' then ba.owner_id is not null and ba.until is null
             when 'suspended' then ba.until > now()
             when 'new' then b.created_at > now() - interval '7 days'
             when 'bots' then b.is_bot
             when 'pages' then b.is_page
             when 'people' then not b.is_bot and not b.is_page
             when 'reported' then exists (select 1 from public.reports r where r.reported_author = b.id and not r.resolved)
             else true end
     order by b.created_at desc
     limit least(greatest(coalesce(p_limit, 50), 1), 200) offset greatest(coalesce(p_offset, 0), 0);
end;
$$;

-- Ban (permanent) and suspend (1 to 30 days). Staff can only act on people
-- with a lower role than their own.
create or replace function public.ban_profile_owner(p_profile uuid, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_owner uuid := public.owner_of(p_profile);
begin
  if not public.has_perm('users.ban') then raise exception 'not_allowed'; end if;
  if v_owner is null or v_owner = auth.uid() then raise exception 'cannot ban this account'; end if;
  if public.staff_rank((select role from public.staff_roles where owner_id = v_owner)) >= public.staff_rank(public.staff_role()) then
    raise exception 'not_allowed';
  end if;
  insert into public.banned_accounts (owner_id, reason, until, created_by)
  values (v_owner, left(coalesce(p_reason, ''), 300), null, auth.uid())
  on conflict (owner_id) do update set reason = excluded.reason, until = null, created_by = excluded.created_by, created_at = now();
  perform public.audit('user.banned', p_profile, jsonb_build_object('reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.suspend_profile_owner(p_profile uuid, p_reason text, p_days int)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_owner uuid := public.owner_of(p_profile);
begin
  if not public.has_perm('users.suspend') then raise exception 'not_allowed'; end if;
  if v_owner is null or v_owner = auth.uid() then raise exception 'cannot suspend this account'; end if;
  if coalesce(p_days, 0) not between 1 and 30 then raise exception 'days must be 1 to 30'; end if;
  if public.staff_rank((select role from public.staff_roles where owner_id = v_owner)) >= public.staff_rank(public.staff_role()) then
    raise exception 'not_allowed';
  end if;
  if exists (select 1 from public.banned_accounts where owner_id = v_owner and until is null) then
    raise exception 'already banned';
  end if;
  insert into public.banned_accounts (owner_id, reason, until, created_by)
  values (v_owner, left(coalesce(p_reason, ''), 300), now() + make_interval(days => p_days), auth.uid())
  on conflict (owner_id) do update set reason = excluded.reason, until = excluded.until,
                                       created_by = excluded.created_by, created_at = now();
  perform public.audit('user.suspended', p_profile, jsonb_build_object('days', p_days, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.unban_profile_owner(p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_owner uuid := public.owner_of(p_profile);
  v_until timestamptz;
  v_found boolean;
begin
  select true, until into v_found, v_until from public.banned_accounts where owner_id = v_owner;
  if not coalesce(v_found, false) then return; end if;
  -- Moderators can lift suspensions; only users.ban can lift a permanent ban.
  if not (public.has_perm('users.ban') or (v_until is not null and public.has_perm('users.suspend'))) then
    raise exception 'not_allowed';
  end if;
  delete from public.banned_accounts where owner_id = v_owner;
  perform public.audit('user.unbanned', p_profile, jsonb_build_object('was_suspension', v_until is not null));
end;
$$;

create or replace function public.profile_is_banned(p_profile uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select public.has_perm('users.view') and exists (
    select 1 from public.banned_accounts
     where owner_id = public.owner_of(p_profile) and (until is null or until > now()));
$$;

drop policy if exists "admins see bans" on public.banned_accounts;
create policy "admins see bans" on public.banned_accounts for select to authenticated
  using (public.has_perm('users.view') or owner_id = auth.uid());

-- Bots
create or replace function public.review_bot_access(p_bot uuid, p_what text, p_approve boolean)
returns void language plpgsql security definer set search_path = public as $$
declare
  v text := case when p_approve then 'yes' else 'declined' end;
begin
  if not public.has_perm('bots.review') then raise exception 'not_allowed'; end if;
  if p_what = 'post' then update public.bots set can_post = v where profile_id = p_bot;
  elsif p_what = 'read' then update public.bots set can_read = v where profile_id = p_bot;
  else raise exception 'unknown permission';
  end if;
  perform public.audit('bot.access_reviewed', p_bot, jsonb_build_object('what', p_what, 'approved', p_approve));
end;
$$;


-- ------------------------------------------------------------
-- 5. Reports and moderation
-- ------------------------------------------------------------

alter table public.reports add column if not exists comment_id bigint references public.comments (id) on delete set null;
alter table public.reports add column if not exists category text not null default 'other';
alter table public.reports add column if not exists resolved_by uuid references auth.users (id) on delete set null;
alter table public.reports add column if not exists resolved_at timestamptz;
alter table public.reports add column if not exists resolution text;
alter table public.reports drop constraint if exists reports_category_check;
alter table public.reports add constraint reports_category_check
  check (category in ('spam', 'harassment', 'hate', 'violence', 'nudity', 'misinformation', 'impersonation', 'self_harm', 'other'));

create or replace function public.reports_before_insert()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if num_nonnulls(new.post_id, new.message_id, new.comment_id) <> 1 then
    raise exception 'report one post, comment or message';
  end if;
  if new.post_id is not null then
    select body, image_url, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.posts where id = new.post_id;
  elsif new.comment_id is not null then
    select body, null, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.comments where id = new.comment_id;
  else
    select body, image_url, sender_id into new.reported_body, new.reported_image, new.reported_author
      from public.messages where id = new.message_id;
  end if;
  new.resolved := false;
  new.resolved_by := null;
  new.resolved_at := null;
  new.resolution := null;
  return new;
end;
$$;

drop policy if exists "report comments you can see" on public.reports;
create policy "report comments you can see" on public.reports as restrictive for insert to authenticated
  with check (comment_id is null or exists (select 1 from public.comments c where c.id = comment_id and public.can_see_post(c.post_id)));

drop policy if exists "admins read reports" on public.reports;
create policy "admins read reports" on public.reports for select to authenticated
  using (public.has_perm('reports.view'));
-- Reports are now resolved through resolve_report (so it is logged).
drop policy if exists "admins resolve reports" on public.reports;
revoke update, delete on public.reports from anon, authenticated;

-- Staff who review reports may read a reported chat message (and only that).
drop policy if exists "see messages in your chats" on public.messages;
create policy "see messages in your chats" on public.messages for select to authenticated
  using (public.in_chat(chat_id)
         or (public.has_perm('reports.view') and exists (select 1 from public.reports r where r.message_id = messages.id)));

-- Post and comment removal by staff goes through resolve_report / mod_remove_* so it's logged.
drop policy if exists "delete own posts, admins and group moderators any" on public.posts;
create policy "delete own posts, admins and group moderators any" on public.posts for delete to authenticated
  using (public.owns(author_id)
         or (community_id is not null and public.community_role(community_id) in ('admin', 'moderator')));
drop policy if exists "delete own comments, admins any" on public.comments;
create policy "delete own comments, admins any" on public.comments for delete to authenticated
  using (public.owns(author_id)
         or exists (select 1 from public.posts p where p.id = post_id and public.owns(p.author_id)));

create or replace function public.mod_remove_post(p_post bigint, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_author uuid := public.post_author(p_post);
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  if v_author is null then return; end if;
  delete from public.posts where id = p_post;
  perform public.audit('content.post_removed', v_author, jsonb_build_object('post_id', p_post, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.mod_remove_comment(p_comment bigint, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_author uuid := (select author_id from public.comments where id = p_comment);
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  if v_author is null then return; end if;
  delete from public.comments where id = p_comment;
  perform public.audit('content.comment_removed', v_author, jsonb_build_object('comment_id', p_comment, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.admin_remove_message(p_message bigint)
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  if not exists (select 1 from public.reports where message_id = p_message) then
    raise exception 'only reported messages';
  end if;
  update public.messages set deleted_at = now() where id = p_message;
  perform public.audit('content.message_removed', (select reported_author from public.reports where message_id = p_message limit 1),
                       jsonb_build_object('message_id', p_message));
end;
$$;

-- Close a report: 'dismiss' or 'remove' (removes the post, comment or message).
create or replace function public.resolve_report(p_report bigint, p_action text, p_note text default '')
returns void language plpgsql security definer set search_path = public as $$
declare
  r public.reports;
begin
  if not public.has_perm('reports.resolve') then raise exception 'not_allowed'; end if;
  select * into r from public.reports where id = p_report;
  if r.id is null then raise exception 'not found'; end if;
  if p_action = 'remove' then
    if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
    if r.post_id is not null then
      delete from public.posts where id = r.post_id;
    elsif r.comment_id is not null then
      delete from public.comments where id = r.comment_id;
    elsif r.message_id is not null then
      update public.messages set deleted_at = now() where id = r.message_id;
    end if;
  elsif p_action <> 'dismiss' then
    raise exception 'bad action';
  end if;
  -- Close every open report about the same thing.
  update public.reports
     set resolved = true, resolved_by = auth.uid(), resolved_at = now(),
         resolution = p_action || case when coalesce(p_note, '') <> '' then ': ' || left(p_note, 200) else '' end
   where id = p_report
      or (not resolved and ((r.post_id is not null and post_id = r.post_id)
                         or (r.comment_id is not null and comment_id = r.comment_id)
                         or (r.message_id is not null and message_id = r.message_id)));
  perform public.audit('report.' || p_action, r.reported_author,
                       jsonb_build_object('report_id', p_report, 'post_id', r.post_id, 'comment_id', r.comment_id,
                                          'message_id', r.message_id, 'note', left(coalesce(p_note, ''), 200)));
end;
$$;

-- The moderation queue, with the saved copy of what was reported.
create or replace function public.mod_reports(p_open boolean default true, p_limit int default 50)
returns table (id bigint, created_at timestamptz, category text, reason text, kind text,
               post_id bigint, comment_id bigint, message_id bigint, still_exists boolean,
               reported_body text, reported_image text,
               author_id uuid, author_username text, author_name text, author_avatar text,
               reporter_username text, author_open_reports bigint,
               resolved_at timestamptz, resolution text)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.has_perm('reports.view') then raise exception 'not_allowed'; end if;
  return query
    select r.id, r.created_at, r.category, r.reason,
           case when r.post_id is not null then 'post' when r.comment_id is not null then 'comment'
                when r.message_id is not null then 'message' else 'deleted' end,
           r.post_id, r.comment_id, r.message_id,
           case when r.post_id is not null then exists (select 1 from public.posts x where x.id = r.post_id)
                when r.comment_id is not null then exists (select 1 from public.comments x where x.id = r.comment_id)
                when r.message_id is not null then exists (select 1 from public.messages x where x.id = r.message_id and x.deleted_at is null)
                else false end,
           r.reported_body, r.reported_image,
           a.id, a.username, a.display_name, a.avatar_url,
           rp.username,
           (select count(*) from public.reports o where o.reported_author = r.reported_author and not o.resolved),
           r.resolved_at, r.resolution
      from public.reports r
      left join public.profiles a on a.id = r.reported_author
      left join public.profiles rp on rp.id = r.reporter
     where r.resolved = not coalesce(p_open, true)
     order by r.created_at desc
     limit least(greatest(coalesce(p_limit, 50), 1), 200);
end;
$$;

-- Only admins may see which profiles belong to the same person.
create or replace function public.linked_profiles(p uuid)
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


-- ------------------------------------------------------------
-- 6. Notifications: new kinds, settings, fewer duplicates
-- ------------------------------------------------------------

alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin'));
create unique index if not exists notifications_one_mention_idx
  on public.notifications (user_id, actor_id, post_id) where kind = 'mention' and post_id is not null;

create table if not exists public.notification_prefs (
  profile_id       uuid primary key references public.profiles (id) on delete cascade,
  push_enabled     boolean not null default true,    -- phone notifications at all
  friend_requests  boolean not null default true,    -- requests and accepted requests
  messages         boolean not null default true,    -- one-to-one chats (push only)
  group_messages   boolean not null default true,    -- group chats (push only)
  mentions         boolean not null default true,
  comments         boolean not null default true,
  reactions        boolean not null default true,    -- likes and reposts
  follows          boolean not null default true,
  account          boolean not null default true,    -- verification, groups, pages, relationships
  updated_at       timestamptz not null default now()
);
alter table public.notification_prefs enable row level security;
drop policy if exists "own notification settings" on public.notification_prefs;
create policy "own notification settings" on public.notification_prefs for select to authenticated
  using (public.owns(profile_id));
drop policy if exists "add own notification settings" on public.notification_prefs;
create policy "add own notification settings" on public.notification_prefs for insert to authenticated
  with check (public.owns(profile_id));
drop policy if exists "change own notification settings" on public.notification_prefs;
create policy "change own notification settings" on public.notification_prefs for update to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id));

create or replace function public.notification_prefs_touch()
returns trigger language plpgsql as $$
begin
  new.updated_at := now();
  return new;
end;
$$;
drop trigger if exists notification_prefs_touch on public.notification_prefs;
create trigger notification_prefs_touch before insert or update on public.notification_prefs
  for each row execute function public.notification_prefs_touch();

-- Does this profile want notifications of this kind? (default: yes)
create or replace function public.notification_wanted(p_user uuid, p_kind text)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce((
    select case
      when p_kind in ('friend_request', 'friend_accept') then n.friend_requests
      when p_kind = 'mention' then n.mentions
      when p_kind = 'comment' then n.comments
      when p_kind in ('like', 'repost') then n.reactions
      when p_kind = 'follow' then n.follows
      when p_kind = 'message' then n.messages
      when p_kind = 'group_message' then n.group_messages
      else n.account end
      from public.notification_prefs n where n.profile_id = p_user), true);
$$;
revoke execute on function public.notification_wanted(uuid, text) from public, anon, authenticated;

create or replace function public.notify(p_user uuid, p_actor uuid, p_kind text, p_post bigint, p_chat uuid default null)
returns void language plpgsql security definer set search_path = public as $$
begin
  if p_user is null or p_user = p_actor or public.blocked_either(p_user, p_actor)
     or (select is_bot from public.profiles where id = p_user)
     or not public.notification_wanted(p_user, p_kind) then
    return;
  end if;
  if p_kind in ('like', 'repost') then
    insert into public.notifications (user_id, actor_id, kind, post_id)
    values (p_user, p_actor, p_kind, p_post)
    on conflict (user_id, actor_id, post_id, kind) where kind in ('like', 'repost') do nothing;
  elsif p_kind = 'mention' and p_post is not null then
    insert into public.notifications (user_id, actor_id, kind, post_id)
    values (p_user, p_actor, p_kind, p_post)
    on conflict (user_id, actor_id, post_id) where kind = 'mention' and post_id is not null do nothing;
  elsif p_kind = 'friend_request' then
    delete from public.notifications where user_id = p_user and actor_id = p_actor and kind = 'friend_request';
    insert into public.notifications (user_id, actor_id, kind) values (p_user, p_actor, p_kind);
  else
    insert into public.notifications (user_id, actor_id, kind, post_id, chat_id)
    values (p_user, p_actor, p_kind, p_post, p_chat);
  end if;
end;
$$;
revoke all on function public.notify(uuid, uuid, text, bigint, uuid) from public, anon, authenticated;


-- ------------------------------------------------------------
-- 7. Friend requests through one safe function
-- ------------------------------------------------------------
-- Returns the new state: 'requested', 'friends'. Tapping twice is harmless.
-- If they had already asked you, this accepts their request instead.

create or replace function public.send_friend_request(p_other uuid)
returns text language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  f public.friendships;
begin
  if v_me is null then raise exception 'not signed in'; end if;
  if public.is_banned() then raise exception 'banned'; end if;
  if p_other is null or p_other = v_me then raise exception 'not_allowed'; end if;
  if not exists (select 1 from public.profiles where id = p_other and not is_page and not is_bot)
     or public.is_page(v_me) or public.blocked_either(v_me, p_other) then
    raise exception 'not_allowed';
  end if;
  select * into f from public.friendships
   where (requester = v_me and addressee = p_other) or (requester = p_other and addressee = v_me);
  if f.id is not null then
    if f.status = 'accepted' then return 'friends'; end if;
    if f.requester = v_me then return 'requested'; end if;
    update public.friendships set status = 'accepted' where id = f.id;
    return 'friends';
  end if;
  insert into public.friendships (requester, addressee) values (v_me, p_other) on conflict do nothing;
  if not found then   -- someone else won a race: report whatever is there now
    select * into f from public.friendships
     where (requester = v_me and addressee = p_other) or (requester = p_other and addressee = v_me);
    return case when f.status = 'accepted' then 'friends' else 'requested' end;
  end if;
  return 'requested';
end;
$$;

-- Accept (true) or decline (false) a request someone sent you.
create or replace function public.respond_friend_request(p_other uuid, p_accept boolean)
returns text language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  f public.friendships;
begin
  select * into f from public.friendships where requester = p_other and addressee = v_me;
  if f.id is null then
    return case when public.are_friends(v_me, p_other) then 'friends' else 'none' end;
  end if;
  if f.status = 'accepted' then return 'friends'; end if;
  if p_accept then
    if public.is_banned() then raise exception 'banned'; end if;
    update public.friendships set status = 'accepted' where id = f.id;
    return 'friends';
  end if;
  delete from public.friendships where id = f.id;
  return 'none';
end;
$$;

-- Cancel a request you sent, or remove a friend.
create or replace function public.remove_friend(p_other uuid)
returns text language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  delete from public.friendships
   where (requester = v_me and addressee = p_other) or (requester = p_other and addressee = v_me);
  return 'none';
end;
$$;

-- Where you stand with someone: 'none', 'requested' (you asked),
-- 'incoming' (they asked), 'friends' or 'self'.
create or replace function public.friend_state(p_other uuid)
returns text language sql stable security definer set search_path = public as $$
  select case
    when p_other = public.me() then 'self'
    when exists (select 1 from public.friendships where status = 'accepted'
                   and ((requester = public.me() and addressee = p_other) or (requester = p_other and addressee = public.me()))) then 'friends'
    when exists (select 1 from public.friendships where requester = public.me() and addressee = p_other) then 'requested'
    when exists (select 1 from public.friendships where requester = p_other and addressee = public.me()) then 'incoming'
    else 'none' end;
$$;

-- Friends, requests you got and requests you sent, with profile details.
create or replace function public.friend_lists()
returns table (relation text, since timestamptz, id uuid, username text, display_name text,
               avatar_url text, verified text, is_bot boolean, bio text)
language sql stable security definer set search_path = public as $$
  select case when f.status = 'accepted' then 'friends'
              when f.addressee = public.me() then 'incoming' else 'outgoing' end,
         f.created_at, p.id, p.username, p.display_name, p.avatar_url, p.verified, p.is_bot, p.bio
    from public.friendships f
    join public.profiles p on p.id = case when f.requester = public.me() then f.addressee else f.requester end
   where (f.requester = public.me() or f.addressee = public.me())
     and not public.blocked_either(public.me(), p.id)
   order by f.created_at desc;
$$;


-- ------------------------------------------------------------
-- 8. Verification
-- ------------------------------------------------------------

alter table public.verification_requests add column if not exists decline_reason text not null default '';
alter table public.verification_requests add column if not exists reviewed_by uuid references auth.users (id) on delete set null;

-- Ask for a tick for the profile (or page) in use. Errors the apps translate:
-- already_verified, pending, too_soon (wait a day after a decline), note_required, bad_link.
create or replace function public.request_verification(p_kind text, p_note text, p_link text default '')
returns bigint language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_id bigint;
  v_link text := trim(coalesce(p_link, ''));
begin
  if v_me is null then raise exception 'not signed in'; end if;
  if public.is_banned() then raise exception 'banned'; end if;
  if (select is_bot from public.profiles where id = v_me) then raise exception 'not_allowed'; end if;
  if (select verified from public.profiles where id = v_me) is not null then raise exception 'already_verified'; end if;
  if p_kind not in ('person', 'creator', 'business') then raise exception 'bad_kind'; end if;
  if char_length(trim(coalesce(p_note, ''))) < 10 then raise exception 'note_required'; end if;
  if v_link <> '' and v_link !~* '^https?://[^\s]+\.[^\s]+' then raise exception 'bad_link'; end if;
  if exists (select 1 from public.verification_requests where profile_id = v_me and status = 'pending') then
    raise exception 'pending';
  end if;
  if exists (select 1 from public.verification_requests
              where profile_id = v_me and status = 'declined' and reviewed_at > now() - interval '1 day') then
    raise exception 'too_soon';
  end if;
  insert into public.verification_requests (profile_id, kind, note, link)
  values (v_me, p_kind, left(trim(p_note), 500), left(v_link, 300))
  returning id into v_id;
  return v_id;
end;
$$;

drop function if exists public.review_verification(bigint, boolean);
create or replace function public.review_verification(p_request bigint, p_approve boolean, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare
  r public.verification_requests;
  v_self boolean;
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  select * into r from public.verification_requests where id = p_request and status = 'pending';
  if r.id is null then raise exception 'not found'; end if;
  -- Nobody approves their own request, except the owner (there is nobody above them).
  v_self := public.owner_of(r.profile_id) = auth.uid() or public.owns(r.profile_id);
  if v_self and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  update public.verification_requests
     set status = case when p_approve then 'approved' else 'declined' end,
         reviewed_at = now(), reviewed_by = auth.uid(),
         decline_reason = case when p_approve then '' else left(coalesce(p_reason, ''), 300) end
   where id = p_request;
  if p_approve then
    update public.profiles set verified = r.kind where id = r.profile_id;
    perform public.notify(r.profile_id, public.me(), 'verified', null);
  else
    perform public.notify(r.profile_id, public.me(), 'verify_declined', null);
  end if;
  perform public.audit(case when p_approve then 'verification.approved' else 'verification.declined' end, r.profile_id,
                       jsonb_build_object('request_id', p_request, 'kind', r.kind, 'self', v_self,
                                          'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.set_verified(p_profile uuid, p_kind text)
returns void language plpgsql security definer set search_path = public as $$
declare v_old text := (select verified from public.profiles where id = p_profile);
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  if p_kind is not null and p_kind not in ('person', 'creator', 'business', 'official') then raise exception 'bad_kind'; end if;
  if (public.owner_of(p_profile) = auth.uid() or public.owns(p_profile)) and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  update public.profiles set verified = p_kind where id = p_profile;
  perform public.audit('verification.set', p_profile, jsonb_build_object('from', v_old, 'to', p_kind));
end;
$$;

-- Pending requests for reviewers, with what they need to decide.
create or replace function public.verification_queue()
returns table (id bigint, kind text, note text, link text, created_at timestamptz,
               profile_id uuid, username text, display_name text, avatar_url text, bio text,
               is_page boolean, profile_created_at timestamptz, followers bigint, posts bigint,
               previous_declines bigint, is_mine boolean)
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  return query
    select v.id, v.kind, v.note, v.link, v.created_at, p.id, p.username, p.display_name, p.avatar_url, p.bio,
           p.is_page, p.created_at,
           (select count(*) from public.follows f where f.followee = p.id),
           (select count(*) from public.posts x where x.author_id = p.id),
           (select count(*) from public.verification_requests d where d.profile_id = p.id and d.status = 'declined'),
           (public.owner_of(p.id) = auth.uid() or public.owns(p.id))
      from public.verification_requests v join public.profiles p on p.id = v.profile_id
     where v.status = 'pending'
     order by v.created_at;
end;
$$;


-- ------------------------------------------------------------
-- 9. Mentions
-- ------------------------------------------------------------
-- Text keeps "@username" so it reads naturally everywhere; when something is
-- saved the database looks each name up and records the real profile id here.
-- Only existing profiles who can actually see the post are counted.

create table if not exists public.mentions (
  id          bigint generated always as identity primary key,
  mentioned   uuid not null references public.profiles (id) on delete cascade,
  author      uuid not null references public.profiles (id) on delete cascade,
  post_id     bigint references public.posts (id) on delete cascade,
  comment_id  bigint references public.comments (id) on delete cascade,
  message_id  bigint references public.messages (id) on delete cascade,
  created_at  timestamptz not null default now(),
  check (num_nonnulls(post_id, comment_id, message_id) = 1)
);
create unique index if not exists mentions_post_idx on public.mentions (post_id, mentioned) where post_id is not null;
create unique index if not exists mentions_comment_idx on public.mentions (comment_id, mentioned) where comment_id is not null;
create unique index if not exists mentions_message_idx on public.mentions (message_id, mentioned) where message_id is not null;
create index if not exists mentions_mentioned_idx on public.mentions (mentioned, created_at desc);

alter table public.mentions enable row level security;
drop policy if exists "see your mentions" on public.mentions;
create policy "see your mentions" on public.mentions for select to authenticated
  using (public.owns(mentioned) or public.owns(author));

-- The usernames written as @name in a text (lowercase, no repeats, at most 10).
create or replace function public.mentioned_usernames(p_body text)
returns setof text language sql immutable set search_path = public as $$
  select distinct lower(m[1])
    from regexp_matches(coalesce(p_body, ''), '(?:^|[^A-Za-z0-9._@-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])', 'g') as m
   limit 10;
$$;

-- Could this profile see this post? (like can_see_post, but for any viewer)
create or replace function public.profile_can_see_post(p_viewer uuid, p_post bigint)
returns boolean language plpgsql stable security definer set search_path = public as $$
declare
  v_author uuid; v_audience text; v_community uuid;
begin
  select author_id, audience, community_id into v_author, v_audience, v_community from public.posts where id = p_post;
  if v_author is null then return false; end if;
  if v_author = p_viewer then return true; end if;
  if public.blocked_either(p_viewer, v_author) then return false; end if;
  if v_community is not null then
    return (select privacy from public.communities where id = v_community) = 'public'
        or exists (select 1 from public.community_members where community_id = v_community
                     and profile_id = p_viewer and status = 'member');
  end if;
  return v_audience = 'public' or public.are_friends(p_viewer, v_author);
end;
$$;

create or replace function public.on_post_mentions()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_user uuid;
begin
  for v_user in
    select p.id from public.profiles p
     where p.username in (select public.mentioned_usernames(new.body))
       and p.id <> new.author_id
       and public.profile_can_see_post(p.id, new.id)
  loop
    insert into public.mentions (mentioned, author, post_id) values (v_user, new.author_id, new.id) on conflict do nothing;
    perform public.notify(v_user, new.author_id, 'mention', new.id);
  end loop;
  return null;
end;
$$;
drop trigger if exists post_mentions on public.posts;
create trigger post_mentions after insert on public.posts
  for each row execute function public.on_post_mentions();

create or replace function public.on_comment_mentions()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_user uuid;
  v_post_author uuid := public.post_author(new.post_id);
begin
  for v_user in
    select p.id from public.profiles p
     where p.username in (select public.mentioned_usernames(new.body))
       and p.id <> new.author_id
       and public.profile_can_see_post(p.id, new.post_id)
  loop
    insert into public.mentions (mentioned, author, comment_id) values (v_user, new.author_id, new.id) on conflict do nothing;
    -- the post's author already gets a "commented" notification
    if v_user <> v_post_author then
      perform public.notify(v_user, new.author_id, 'mention', new.post_id);
    end if;
  end loop;
  return null;
end;
$$;
drop trigger if exists comment_mentions on public.comments;
create trigger comment_mentions after insert on public.comments
  for each row execute function public.on_comment_mentions();

-- After a new chat message: as before, plus mentions are recorded. Only members
-- of a group chat can be mentioned in it.
create or replace function public.messages_after_insert()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_kind text;
  v_user uuid;
begin
  update public.chats set last_message_at = new.created_at where id = new.chat_id returning kind into v_kind;
  update public.chat_members set last_read_id = new.id where chat_id = new.chat_id and profile_id = new.sender_id;
  update public.chat_members set hidden = false where chat_id = new.chat_id and hidden;
  if v_kind = 'group' and new.sender_id is not null and new.body ~ '@[A-Za-z0-9]' then
    for v_user in
      select m.profile_id from public.chat_members m
      join public.profiles p on p.id = m.profile_id
      where m.chat_id = new.chat_id
        and m.profile_id <> new.sender_id
        and p.username in (select public.mentioned_usernames(new.body))
    loop
      insert into public.mentions (mentioned, author, message_id) values (v_user, new.sender_id, new.id) on conflict do nothing;
      perform public.notify(v_user, new.sender_id, 'mention', null, new.chat_id);
    end loop;
  end if;
  return null;
end;
$$;

-- Suggestions while typing "@": members of the chat, or friends first then others.
create or replace function public.mention_suggestions(p_query text, p_chat uuid default null, p_limit int default 8)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_friend boolean)
language sql stable security invoker set search_path = public as $$
  select p.id, p.username, p.display_name, p.avatar_url, p.verified, public.are_friends(public.me(), p.id)
    from public.profiles p
   where p.id <> public.me()
     and (p.username like lower(replace(replace(coalesce(p_query, ''), '%', ''), '_', '\_')) || '%'
          or lower(p.display_name) like lower(replace(replace(coalesce(p_query, ''), '%', ''), '_', '\_')) || '%')
     and not public.has_blocked(public.me(), p.id)
     and (p_chat is null or exists (select 1 from public.chat_members m where m.chat_id = p_chat and m.profile_id = p.id))
   order by public.are_friends(public.me(), p.id) desc, p.username = lower(coalesce(p_query, '')) desc, p.username
   limit least(greatest(coalesce(p_limit, 8), 1), 20);
$$;


-- ------------------------------------------------------------
-- 10. Search and feed
-- ------------------------------------------------------------

create index if not exists profiles_username_trgm_idx on public.profiles using gin (username extensions.gin_trgm_ops);
create index if not exists profiles_name_trgm_idx on public.profiles using gin (lower(display_name) extensions.gin_trgm_ops);
create index if not exists posts_body_trgm_idx on public.posts using gin (lower(body) extensions.gin_trgm_ops);
create index if not exists communities_name_trgm_idx on public.communities using gin (lower(name) extensions.gin_trgm_ops);
create index if not exists likes_post_idx on public.likes (post_id);
create index if not exists follows_follower_idx on public.follows (follower);

-- One search for everything. Runs with the searcher's own permissions, so
-- privacy rules (private posts, private groups' posts, blocks) all apply.
-- p_kind: 'all', 'people', 'pages', 'groups' or 'posts'.
create or replace function public.search_all(p_query text, p_kind text default 'all', p_limit int default 20, p_offset int default 0)
returns table (kind text, id text, title text, subtitle text, body text, image_url text, verified text,
               created_at timestamptz, score real, extra jsonb)
language plpgsql stable security invoker set search_path = public, extensions as $$
declare
  q text := lower(trim(coalesce(p_query, '')));
  pat text;
  lim int := least(greatest(coalesce(p_limit, 20), 1), 50);
  off int := greatest(coalesce(p_offset, 0), 0);
  v_me uuid := public.me();
begin
  q := ltrim(q, '@#');
  if char_length(q) < 1 then return; end if;
  pat := '%' || replace(replace(replace(q, '\', '\\'), '%', '\%'), '_', '\_') || '%';
  return query
  select * from (
    select 'person'::text, p.id::text, p.display_name, '@' || p.username, p.bio, p.avatar_url, p.verified, p.created_at,
           (case when p.username = q then 3 when p.username like q || '%' or lower(p.display_name) like q || '%' then 2 else 1 end
            + greatest(similarity(p.username, q), similarity(lower(p.display_name), q)))::real,
           jsonb_build_object('username', p.username, 'is_bot', p.is_bot)
      from public.profiles p
     where p_kind in ('all', 'people') and not p.is_page
       and (p.username like pat or lower(p.display_name) like pat)
       and (v_me is null or not public.has_blocked(v_me, p.id))
    union all
    select 'page', p.id::text, p.display_name, '@' || p.username, p.bio, p.avatar_url, p.verified, p.created_at,
           (case when p.username = q then 3 when lower(p.display_name) like q || '%' then 2 else 1 end
            + greatest(similarity(p.username, q), similarity(lower(p.display_name), q)))::real,
           jsonb_build_object('username', p.username, 'category', p.page_category)
      from public.profiles p
     where p_kind in ('all', 'pages') and p.is_page
       and (p.username like pat or lower(p.display_name) like pat or lower(p.page_category) like pat)
       and (v_me is null or not public.has_blocked(v_me, p.id))
    union all
    select 'group', c.id::text, c.name, c.privacy, c.description, c.cover_url, null::text, c.created_at,
           (case when lower(c.name) like q || '%' then 2 else 1 end + similarity(lower(c.name), q))::real,
           jsonb_build_object('slug', c.slug, 'privacy', c.privacy,
                              'members', (select count(*) from public.community_members m where m.community_id = c.id and m.status = 'member'))
      from public.communities c
     where p_kind in ('all', 'groups')
       and (lower(c.name) like pat or lower(c.description) like pat or c.slug like pat)
    union all
    select 'post', po.id::text, a.display_name, '@' || a.username, po.body, po.image_url, a.verified, po.created_at,
           (0.5 + similarity(lower(po.body), q))::real,
           jsonb_build_object('author_id', a.id, 'username', a.username, 'avatar_url', a.avatar_url,
                              'community_id', po.community_id)
      from public.posts po join public.profiles a on a.id = po.author_id
     where p_kind in ('all', 'posts')
       and lower(po.body) like pat
       and (v_me is null or not public.has_blocked(v_me, po.author_id))
  ) r (kind, id, title, subtitle, body, image_url, verified, created_at, score, extra)
  order by r.score desc, r.created_at desc
  limit lim offset off;
end;
$$;

-- Posts for the feed, a profile, a group or one post, newest first, with counts.
-- p_tab: 'for_you' (every post you may see, newest first: a place to add
-- ranking later through the "score" column), 'following' or 'friends'.
create or replace function public.feed_posts(p_tab text default 'for_you', p_before timestamptz default null,
                                             p_limit int default 20, p_author uuid default null,
                                             p_community uuid default null, p_post bigint default null)
returns table (id bigint, body text, audience text, image_url text, created_at timestamptz, community_id uuid,
               author_id uuid, author_username text, author_name text, author_avatar text, author_verified text,
               author_is_bot boolean, author_is_page boolean,
               like_count bigint, comment_count bigint, repost_count bigint,
               liked_by_me boolean, reposted_by_me boolean, score double precision)
language sql stable security invoker set search_path = public as $$
  with me as (select public.me() as id)
  select po.id, po.body, po.audience, po.image_url, po.created_at, po.community_id,
         a.id, a.username, a.display_name, a.avatar_url, a.verified, a.is_bot, a.is_page,
         (select count(*) from public.likes l where l.post_id = po.id),
         (select count(*) from public.comments c where c.post_id = po.id),
         (select count(*) from public.reposts r where r.post_id = po.id),
         exists (select 1 from public.likes l where l.post_id = po.id and l.user_id = (select id from me)),
         exists (select 1 from public.reposts r where r.post_id = po.id and r.profile_id = (select id from me)),
         extract(epoch from po.created_at)::double precision
    from public.posts po
    join public.profiles a on a.id = po.author_id
   where (p_before is null or po.created_at < p_before)
     and case
           when p_post is not null then po.id = p_post
           when p_community is not null then po.community_id = p_community
           when p_author is not null then po.author_id = p_author and po.community_id is null
           when p_tab = 'friends' then po.community_id is null
                and (po.author_id = (select id from me) or public.are_friends((select id from me), po.author_id))
           when p_tab = 'following' then po.community_id is null
                and (po.author_id = (select id from me)
                     or public.are_friends((select id from me), po.author_id)
                     or exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = po.author_id))
           else po.community_id is null
         end
   order by po.created_at desc
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$$;


-- ------------------------------------------------------------
-- 11. Phone push notifications (Android)
-- ------------------------------------------------------------
-- One row per phone. Only the account that owns it can see it. The push
-- sender (Supabase Edge Function "push") reads them with its server key.

create table if not exists public.push_devices (
  id           bigint generated always as identity primary key,
  owner_id     uuid not null references auth.users (id) on delete cascade,
  token        text not null unique check (char_length(token) between 20 and 4096),
  platform     text not null default 'android' check (platform in ('android')),
  app_version  int,
  device_name  text not null default '' check (char_length(device_name) <= 80),
  created_at   timestamptz not null default now(),
  last_seen_at timestamptz not null default now()
);
create index if not exists push_devices_owner_idx on public.push_devices (owner_id);
alter table public.push_devices enable row level security;
drop policy if exists "see own devices" on public.push_devices;
create policy "see own devices" on public.push_devices for select to authenticated
  using (owner_id = auth.uid());
drop policy if exists "remove own devices" on public.push_devices;
create policy "remove own devices" on public.push_devices for delete to authenticated
  using (owner_id = auth.uid());

-- Called by the app after sign-in and whenever Firebase gives it a new token.
-- A phone that changes account moves to the new account.
create or replace function public.register_push_device(p_token text, p_app_version int default null, p_device_name text default '')
returns void language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'not signed in'; end if;
  insert into public.push_devices (owner_id, token, app_version, device_name)
  values (auth.uid(), p_token, p_app_version, left(coalesce(p_device_name, ''), 80))
  on conflict (token) do update
    set owner_id = excluded.owner_id, app_version = excluded.app_version,
        device_name = excluded.device_name, last_seen_at = now();
  -- keep at most 10 phones per account
  delete from public.push_devices where owner_id = auth.uid() and id not in (
    select id from public.push_devices where owner_id = auth.uid() order by last_seen_at desc limit 10);
end;
$$;

-- Called by the app when signing out.
create or replace function public.unregister_push_device(p_token text)
returns void language sql security definer set search_path = public as $$
  delete from public.push_devices where token = p_token and owner_id = auth.uid();
$$;


-- ------------------------------------------------------------
-- 12. Experimental: activity sharing ("Listening to ...")
-- ------------------------------------------------------------
-- Off unless the person turns on "share_app_activity". The phone keeps the raw
-- information; only a short line is stored here, and it expires after
-- 15 minutes unless the phone refreshes it.

create table if not exists public.shared_activity (
  profile_id  uuid primary key references public.profiles (id) on delete cascade,
  kind        text not null check (kind in ('app', 'media', 'game')),
  app_name    text not null default '' check (char_length(app_name) <= 40),
  title       text not null default '' check (char_length(title) <= 100),
  artist      text not null default '' check (char_length(artist) <= 100),
  updated_at  timestamptz not null default now(),
  expires_at  timestamptz not null default now() + interval '15 minutes'
);
alter table public.shared_activity enable row level security;
drop policy if exists "see allowed activity" on public.shared_activity;
create policy "see allowed activity" on public.shared_activity for select to authenticated
  using (public.owns(profile_id)
         or (expires_at > now() and public.can_see_status(profile_id)
             and coalesce((select share_app_activity from public.profiles where id = profile_id), false)));
drop policy if exists "share own activity" on public.shared_activity;
create policy "share own activity" on public.shared_activity for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned()
              and coalesce((select share_app_activity from public.profiles where id = profile_id), false));
drop policy if exists "update own activity" on public.shared_activity;
create policy "update own activity" on public.shared_activity for update to authenticated
  using (public.owns(profile_id))
  with check (public.owns(profile_id) and coalesce((select share_app_activity from public.profiles where id = profile_id), false));
drop policy if exists "delete own activity" on public.shared_activity;
create policy "delete own activity" on public.shared_activity for delete to authenticated
  using (public.owns(profile_id));

create or replace function public.shared_activity_touch()
returns trigger language plpgsql as $$
begin
  new.updated_at := now();
  new.expires_at := now() + interval '15 minutes';
  return new;
end;
$$;
drop trigger if exists shared_activity_touch on public.shared_activity;
create trigger shared_activity_touch before insert or update on public.shared_activity
  for each row execute function public.shared_activity_touch();

-- Turning sharing off deletes what was shared straight away.
create or replace function public.clear_activity_when_off()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.share_app_activity and not new.share_app_activity then
    delete from public.shared_activity where profile_id = new.id;
  end if;
  return null;
end;
$$;
drop trigger if exists clear_activity_when_off on public.profiles;
create trigger clear_activity_when_off after update of share_app_activity on public.profiles
  for each row execute function public.clear_activity_when_off();


-- ------------------------------------------------------------
-- 13. Function permissions
-- ------------------------------------------------------------

revoke execute on function public.audit(text, uuid, jsonb, text) from public, anon, authenticated;
revoke execute on function public.profile_can_see_post(uuid, bigint) from public, anon, authenticated;
revoke execute on function public.on_post_mentions(), public.on_comment_mentions(), public.clear_activity_when_off()
  from public, anon, authenticated;
revoke execute on function public.mentioned_usernames(text), public.staff_rank(text), public.role_permissions(text) from public, anon;
grant execute on function public.mentioned_usernames(text), public.staff_rank(text), public.role_permissions(text) to authenticated;

revoke execute on function
  public.staff_role(), public.has_perm(text), public.is_staff(), public.my_staff(),
  public.set_staff_role(uuid, text), public.staff_list(), public.admin_overview(),
  public.admin_users(text, text, int, int), public.suspend_profile_owner(uuid, text, int),
  public.mod_remove_post(bigint, text), public.mod_remove_comment(bigint, text),
  public.resolve_report(bigint, text, text), public.mod_reports(boolean, int),
  public.send_friend_request(uuid), public.respond_friend_request(uuid, boolean), public.remove_friend(uuid),
  public.friend_state(uuid), public.friend_lists(),
  public.request_verification(text, text, text), public.review_verification(bigint, boolean, text),
  public.verification_queue(), public.mention_suggestions(text, uuid, int),
  public.search_all(text, text, int, int),
  public.feed_posts(text, timestamptz, int, uuid, uuid, bigint),
  public.register_push_device(text, int, text), public.unregister_push_device(text)
  from public, anon;
grant execute on function
  public.staff_role(), public.has_perm(text), public.is_staff(), public.my_staff(),
  public.set_staff_role(uuid, text), public.staff_list(), public.admin_overview(),
  public.admin_users(text, text, int, int), public.suspend_profile_owner(uuid, text, int),
  public.mod_remove_post(bigint, text), public.mod_remove_comment(bigint, text),
  public.resolve_report(bigint, text, text), public.mod_reports(boolean, int),
  public.send_friend_request(uuid), public.respond_friend_request(uuid, boolean), public.remove_friend(uuid),
  public.friend_state(uuid), public.friend_lists(),
  public.request_verification(text, text, text), public.review_verification(bigint, boolean, text),
  public.verification_queue(), public.mention_suggestions(text, uuid, int),
  public.search_all(text, text, int, int),
  public.feed_posts(text, timestamptz, int, uuid, uuid, bigint),
  public.register_push_device(text, int, text), public.unregister_push_device(text)
  to authenticated;
-- Re-stated because "create or replace" keeps them, but a fresh database needs them.
revoke execute on function public.is_banned(), public.owner_banned(uuid), public.is_admin(),
  public.ban_profile_owner(uuid, text), public.unban_profile_owner(uuid), public.profile_is_banned(uuid),
  public.admin_remove_message(bigint), public.set_verified(uuid, text), public.review_bot_access(uuid, text, boolean),
  public.linked_profiles(uuid) from public, anon;
grant execute on function public.is_banned(), public.owner_banned(uuid), public.is_admin(),
  public.ban_profile_owner(uuid, text), public.unban_profile_owner(uuid), public.profile_is_banned(uuid),
  public.admin_remove_message(bigint), public.set_verified(uuid, text), public.review_bot_access(uuid, text, boolean),
  public.linked_profiles(uuid) to authenticated;
-- Anyone (even before signing up) may check if a username is free.
grant execute on function public.username_status(text) to anon, authenticated;


-- ------------------------------------------------------------
-- 14. Table access and live updates
-- ------------------------------------------------------------

grant select on public.staff_roles, public.audit_log, public.mentions, public.push_devices to authenticated;
revoke insert, update, delete on public.staff_roles, public.audit_log, public.mentions from anon, authenticated;
revoke insert, update on public.push_devices from anon, authenticated;
grant delete on public.push_devices to authenticated;
revoke all on public.staff_roles, public.audit_log, public.mentions, public.push_devices,
              public.notification_prefs, public.shared_activity from anon;
grant select, insert, update on public.notification_prefs to authenticated;
revoke delete on public.notification_prefs from authenticated;
grant select, insert, update, delete on public.shared_activity to authenticated;
revoke update, delete on public.reports from anon, authenticated;
revoke insert, update, delete on public.banned_accounts from anon, authenticated;

do $$
declare t text;
begin
  foreach t in array array['shared_activity'] loop
    if not exists (select 1 from pg_publication_tables
                    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t) then
      execute format('alter publication supabase_realtime add table public.%I', t);
    end if;
  end loop;
end $$;
