-- 010: a fuller staff dashboard.
-- Safe to run more than once.
--
-- Every function below checks the person's staff power itself (has_perm), and
-- every change is written to the audit log. Nothing here reads private chats:
-- the content lists only show public posts and comments (and never posts from
-- private groups); anything else reaches staff only when someone reports it.

-- ------------------------------------------------------------------ activity by day

-- Counts only (no content): sign-ups, posts, comments and messages per day.
create or replace function public.admin_activity(p_days int default 14)
returns table (day date, signups bigint, posts bigint, comments bigint, messages bigint)
language plpgsql stable security definer set search_path = public, auth as $$
declare v_days int := least(greatest(coalesce(p_days, 14), 1), 90);
begin
  if not public.has_perm('stats.view') then raise exception 'not_allowed'; end if;
  return query
    with days as (
      select (current_date - g)::date as d from generate_series(0, v_days - 1) g
    )
    select d,
           (select count(*) from auth.users u where u.created_at::date = d),
           (select count(*) from public.posts p where p.created_at::date = d),
           (select count(*) from public.comments c where c.created_at::date = d),
           (select count(*) from public.messages m where m.created_at::date = d)
      from days order by d;
end;
$$;

-- ------------------------------------------------------------------ one person, in full

create or replace function public.admin_user_detail(p_profile uuid)
returns json language plpgsql stable security definer set search_path = public, auth as $$
declare
  v_acct uuid := public.owner_of(p_profile);
  v json;
begin
  if not public.has_perm('users.view') then raise exception 'not_allowed'; end if;
  select json_build_object(
    'id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url,
    'cover_url', p.cover_url, 'bio', p.bio, 'verified', p.verified, 'is_bot', p.is_bot, 'is_page', p.is_page,
    'reach', p.reach, 'created_at', p.created_at,
    'email', case when public.has_perm('users.email') then (select u.email::text from auth.users u where u.id = v_acct) end,
    'last_sign_in_at', (select u.last_sign_in_at from auth.users u where u.id = v_acct),
    'role', (select s.role from public.staff_roles s where s.owner_id = v_acct),
    'ban_state', (select case when ba.until is null then 'banned' when ba.until > now() then 'suspended' else 'none' end
                    from public.banned_accounts ba where ba.owner_id = v_acct),
    'ban_until', (select ba.until from public.banned_accounts ba where ba.owner_id = v_acct),
    'ban_reason', (select ba.reason from public.banned_accounts ba where ba.owner_id = v_acct),
    'restriction', (select row_to_json(r) from public.restrictions r
                     where r.profile_id = p.id and (r.until is null or r.until > now())),
    'badges', coalesce((select b.badges from public.profile_badges b where b.id = p.id), '{}'),
    'posts', (select count(*) from public.posts x where x.author_id = p.id),
    'comments', (select count(*) from public.comments x where x.author_id = p.id),
    'friends', (select count(*) from public.friendships f where f.status = 'accepted' and p.id in (f.requester, f.addressee)),
    'followers', (select count(*) from public.follows f where f.followee = p.id),
    'reports_against', (select count(*) from public.reports r where r.reported_author = p.id),
    'open_reports_against', (select count(*) from public.reports r where r.reported_author = p.id and not r.resolved),
    'reports_made', (select count(*) from public.reports r where r.reporter = p.id)
  ) into v
  from public.profiles p where p.id = p_profile;
  return v;
end;
$$;

-- ------------------------------------------------------------------ content to moderate

-- Recent public posts (not from private groups), newest first; search by text
-- or by author. Staff with content.remove use this to clean up.
create or replace function public.admin_posts(p_query text default '', p_author uuid default null,
                                              p_limit int default 30, p_offset int default 0)
returns table (id bigint, author_id uuid, author_username text, author_name text, author_avatar text,
               body text, image_url text, created_at timestamptz, community_name text,
               likes bigint, comments bigint, reports bigint, boost real)
language plpgsql stable security definer set search_path = public as $$
declare
  v_q text := '%' || replace(replace(replace(lower(trim(coalesce(p_query, ''))), '\', '\\'), '%', '\%'), '_', '\_') || '%';
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  return query
    select p.id, a.id, a.username, a.display_name, a.avatar_url, p.body, p.image_url, p.created_at, c.name,
           (select count(*) from public.likes l where l.post_id = p.id),
           (select count(*) from public.comments x where x.post_id = p.id),
           (select count(*) from public.reports r where r.post_id = p.id),
           p.boost
      from public.posts p
      join public.profiles a on a.id = p.author_id
      left join public.communities c on c.id = p.community_id
     where p.audience = 'public'
       and (c.id is null or c.privacy = 'public')
       and (p_author is null or p.author_id = p_author)
       and (lower(p.body) like v_q or a.username like v_q or lower(a.display_name) like v_q)
     order by p.created_at desc
     limit least(greatest(coalesce(p_limit, 30), 1), 100) offset greatest(coalesce(p_offset, 0), 0);
end;
$$;

-- Recent comments on those same public posts.
create or replace function public.admin_comments(p_query text default '', p_author uuid default null,
                                                 p_limit int default 30, p_offset int default 0)
returns table (id bigint, post_id bigint, author_id uuid, author_username text, author_name text,
               author_avatar text, body text, created_at timestamptz)
language plpgsql stable security definer set search_path = public as $$
declare
  v_q text := '%' || replace(replace(replace(lower(trim(coalesce(p_query, ''))), '\', '\\'), '%', '\%'), '_', '\_') || '%';
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  return query
    select x.id, x.post_id, a.id, a.username, a.display_name, a.avatar_url, x.body, x.created_at
      from public.comments x
      join public.posts p on p.id = x.post_id
      join public.profiles a on a.id = x.author_id
      left join public.communities c on c.id = p.community_id
     where p.audience = 'public'
       and (c.id is null or c.privacy = 'public')
       and (p_author is null or x.author_id = p_author)
       and (lower(x.body) like v_q or a.username like v_q or lower(a.display_name) like v_q)
     order by x.created_at desc
     limit least(greatest(coalesce(p_limit, 30), 1), 100) offset greatest(coalesce(p_offset, 0), 0);
end;
$$;

-- ------------------------------------------------------------------ groups

create or replace function public.admin_groups(p_query text default '', p_limit int default 50)
returns table (id uuid, slug text, name text, description text, cover_url text, privacy text,
               members bigint, posts bigint, created_at timestamptz, creator_username text)
language plpgsql stable security definer set search_path = public as $$
declare
  v_q text := '%' || replace(replace(replace(lower(trim(coalesce(p_query, ''))), '\', '\\'), '%', '\%'), '_', '\_') || '%';
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  return query
    select c.id, c.slug, c.name, c.description, c.cover_url, c.privacy,
           (select count(*) from public.community_members m where m.community_id = c.id and m.status = 'member'),
           (select count(*) from public.posts p where p.community_id = c.id),
           c.created_at, (select pr.username from public.profiles pr where pr.id = c.created_by)
      from public.communities c
     where lower(c.name) like v_q or c.slug like v_q
     order by c.created_at desc
     limit least(greatest(coalesce(p_limit, 50), 1), 200);
end;
$$;

-- Delete a group and everything posted in it (admins and the owner only).
create or replace function public.admin_delete_group(p_group uuid, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_name text := (select name from public.communities where id = p_group);
        v_creator uuid := (select created_by from public.communities where id = p_group);
begin
  if public.staff_rank(public.staff_role()) < 3 then raise exception 'not_allowed'; end if;
  if v_name is null then return; end if;
  delete from public.communities where id = p_group;
  perform public.audit('group.deleted', v_creator,
    jsonb_build_object('group', v_name, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

-- ------------------------------------------------------------------ announcement

-- One message shown at the top of the app for everyone (for example "Porch will be
-- down for 10 minutes tonight"). Only the owner can set it.
create table if not exists public.site_announcement (
  id          int primary key default 1 check (id = 1),
  body        text not null check (char_length(trim(body)) between 1 and 300),
  link        text check (link is null or (link ~ '^https://' and char_length(link) <= 300)),
  tone        text not null default 'info' check (tone in ('info', 'warning', 'celebrate')),
  updated_by  uuid references public.profiles (id) on delete set null,
  updated_at  timestamptz not null default now()
);
alter table public.site_announcement enable row level security;
drop policy if exists "everyone signed in reads it" on public.site_announcement;
create policy "everyone signed in reads it" on public.site_announcement for select to authenticated using (true);
revoke insert, update, delete on public.site_announcement from anon, authenticated;
grant select on public.site_announcement to authenticated;

create or replace function public.set_announcement(p_body text, p_link text default null, p_tone text default 'info')
returns void language plpgsql security definer set search_path = public as $$
declare v_body text := nullif(trim(coalesce(p_body, '')), '');
        v_link text := nullif(trim(coalesce(p_link, '')), '');
begin
  if not public.has_perm('platform.config') then raise exception 'not_allowed'; end if;
  if v_body is null then
    delete from public.site_announcement;
    perform public.audit('announcement.cleared', null);
    return;
  end if;
  if v_link is not null and (v_link !~ '^https://' or char_length(v_link) > 300) then raise exception 'bad_link'; end if;
  insert into public.site_announcement (id, body, link, tone, updated_by, updated_at)
  values (1, left(v_body, 300), v_link, coalesce(nullif(p_tone, ''), 'info'), public.me(), now())
  on conflict (id) do update set body = excluded.body, link = excluded.link, tone = excluded.tone,
                                 updated_by = excluded.updated_by, updated_at = now();
  perform public.audit('announcement.set', null, jsonb_build_object('body', left(v_body, 300)));
end;
$$;

-- Live updates so the banner appears without a refresh.
do $$ begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
     and not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'site_announcement') then
    alter publication supabase_realtime add table public.site_announcement;
  end if;
end $$;

-- ------------------------------------------------------------------ permissions

revoke execute on function public.admin_activity(int), public.admin_user_detail(uuid),
  public.admin_posts(text, uuid, int, int), public.admin_comments(text, uuid, int, int),
  public.admin_groups(text, int), public.admin_delete_group(uuid, text),
  public.set_announcement(text, text, text)
  from public, anon;
grant execute on function public.admin_activity(int), public.admin_user_detail(uuid),
  public.admin_posts(text, uuid, int, int), public.admin_comments(text, uuid, int, int),
  public.admin_groups(text, int), public.admin_delete_group(uuid, text),
  public.set_announcement(text, text, text)
  to authenticated;
