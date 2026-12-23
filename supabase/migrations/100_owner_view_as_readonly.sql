-- 100: owner-only, read-only "See as them" support viewer.
-- Re-runnable. No impersonated login, changed account settings, message sends, or push.
-- Every entry/exit is recorded through public.audit. Private reads require a
-- documented reason and recent MFA, just like the existing owner investigation.
create table if not exists public.owner_view_as_sessions (
  id uuid primary key default gen_random_uuid(),
  actor_account uuid not null references auth.users(id) on delete cascade,
  target_profile uuid not null references public.profiles(id) on delete cascade,
  reason text not null check (char_length(reason) between 10 and 500),
  started_at timestamptz not null default now(),
  last_active_at timestamptz not null default now(),
  ended_at timestamptz
);
create index if not exists owner_view_as_actor_idx on public.owner_view_as_sessions
  (actor_account, last_active_at desc);
alter table public.owner_view_as_sessions enable row level security;
-- No direct client policy: only the audited functions below can use this table.
revoke all on table public.owner_view_as_sessions from public, anon, authenticated;

-- Reserved for the next (separate) post-as implementation; ordinary client
-- messages must not be allowed to forge staff attribution.
alter table public.messages add column if not exists written_by_admin uuid
  references auth.users(id) on delete set null;
create or replace function porch_private.guard_message_admin_attribution()
returns trigger language plpgsql set search_path = public as $$
begin
  if current_user = 'authenticated' then
    if tg_op = 'INSERT' and new.written_by_admin is not null then
      raise exception 'not_allowed';
    end if;
    if tg_op = 'UPDATE' and new.written_by_admin is distinct from old.written_by_admin then
      raise exception 'not_allowed';
    end if;
  end if;
  return new;
end;
$$;
revoke all on function porch_private.guard_message_admin_attribution()
  from public, anon, authenticated;
drop trigger if exists guard_message_admin_attribution on public.messages;
create trigger guard_message_admin_attribution
  before insert or update of written_by_admin on public.messages
  for each row execute function porch_private.guard_message_admin_attribution();

create or replace function public.owner_view_as_start(p_profile uuid, p_reason text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_reason text := left(trim(coalesce(p_reason, '')), 500);
  v_session uuid;
  v_profile public.profiles;
begin
  perform porch_private.require_owner_investigation(v_reason);
  select * into v_profile from public.profiles where id = p_profile;
  if not found or public.owner_of(p_profile) = auth.uid() then
    raise exception 'not_allowed';
  end if;
  insert into public.owner_view_as_sessions (actor_account, target_profile, reason)
  values (auth.uid(), p_profile, v_reason) returning id into v_session;
  perform public.audit('account.view_as_enter', p_profile,
    jsonb_build_object('session', v_session, 'mode', 'read_only', 'reason', v_reason));
  return jsonb_build_object('session_id', v_session);
end;
$$;

-- For every read, verify owner identity, session ownership, and the 20-minute
-- inactivity limit. Expiry returns NULL instead of raising an exception so
-- the matching exit audit is committed (exceptions roll back audit inserts).
create or replace function porch_private.owner_view_as_check(p_session uuid)
returns public.owner_view_as_sessions
language plpgsql security definer set search_path = public, pg_temp as $$
declare v public.owner_view_as_sessions;
begin
  if public.staff_role() is distinct from 'owner' or (auth.jwt()->>'aal') is distinct from 'aal2' then
    raise exception 'not_allowed';
  end if;
  select * into v from public.owner_view_as_sessions
   where id = p_session and actor_account = auth.uid() for update;
  if not found then raise exception 'not_allowed'; end if;
  if v.ended_at is not null then return null; end if;
  if v.last_active_at <= now() - interval '20 minutes' then
    update public.owner_view_as_sessions set ended_at = now() where id = p_session;
    perform public.audit('account.view_as_exit', v.target_profile,
      jsonb_build_object('session', v.id, 'reason', 'idle_timeout'));
    return null;
  end if;
  update public.owner_view_as_sessions set last_active_at = now() where id = p_session;
  return v;
end;
$$;
revoke all on function porch_private.owner_view_as_check(uuid)
  from public, anon, authenticated;

create or replace function public.owner_view_as_touch(p_session uuid)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
declare v public.owner_view_as_sessions;
begin
  v := porch_private.owner_view_as_check(p_session);
  return v.id is not null;
end;
$$;

create or replace function public.owner_view_as_end(p_session uuid, p_reason text default 'manual')
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v public.owner_view_as_sessions;
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  select * into v from public.owner_view_as_sessions
   where id = p_session and actor_account = auth.uid() for update;
  if not found then raise exception 'not_allowed'; end if;
  if v.ended_at is not null then return; end if;
  update public.owner_view_as_sessions set ended_at = now() where id = p_session;
  perform public.audit('account.view_as_exit', v.target_profile,
    jsonb_build_object('session', v.id, 'reason',
      case when p_reason = 'idle_timeout' then 'idle_timeout' else 'manual' end));
end;
$$;

-- This is a support preview, not a swapped auth identity. It never changes
-- me(), read markers, notification state, or profile_owners. Every displayed
-- item is scoped to the target's own profile or to chats they belong to.
create or replace function public.owner_view_as_read(
  p_session uuid, p_section text default 'posts',
  p_chat uuid default null, p_before bigint default null, p_limit integer default 30
)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v public.owner_view_as_sessions;
  v_profile jsonb;
  v_rows jsonb := '[]'::jsonb;
  v_limit integer := least(greatest(coalesce(p_limit, 30), 1), 50);
begin
  v := porch_private.owner_view_as_check(p_session);
  if v.id is null then return jsonb_build_object('expired', true); end if;
  select jsonb_build_object('id', p.id, 'display_name', p.display_name,
    'username', p.username, 'avatar_url', p.avatar_url, 'cover_url', p.cover_url,
    'bio', p.bio, 'verified', p.verified, 'created_at', p.created_at)
    into v_profile from public.profiles p where p.id = v.target_profile;

  if p_section = 'posts' then
    select coalesce(jsonb_agg(to_jsonb(x) order by x.id desc), '[]'::jsonb) into v_rows
    from (
      select p.id, p.body, p.image_url, p.audience, p.created_at, p.community_id
        from public.posts p
       where p.author_id = v.target_profile
         and (p_before is null or p.id < p_before)
       order by p.id desc limit v_limit
    ) x;

  elsif p_section = 'chats' then
    select coalesce(jsonb_agg(to_jsonb(x) order by x.last_message_at desc), '[]'::jsonb) into v_rows
    from (
      select c.id, c.kind, c.name, c.last_message_at,
             (select string_agg(p.display_name, ', ' order by p.display_name)
                from public.chat_members members
                join public.profiles p on p.id = members.profile_id
               where members.chat_id = c.id and members.profile_id <> v.target_profile) as members
        from public.chat_members member
        join public.chats c on c.id = member.chat_id
       where member.profile_id = v.target_profile and not member.hidden
       order by c.last_message_at desc limit v_limit
    ) x;

  elsif p_section = 'messages' then
    if p_chat is null or not exists (
      select 1 from public.chat_members where profile_id = v.target_profile and chat_id = p_chat
    ) then raise exception 'not_allowed'; end if;
    select coalesce(jsonb_agg(to_jsonb(x) order by x.id desc), '[]'::jsonb) into v_rows
    from (
      select m.id, m.body, m.image_url, m.audio_url, m.created_at,
             sender.display_name as sender_name, sender.username as sender_username,
             m.sender_id = v.target_profile as mine
        from public.messages m
        left join public.profiles sender on sender.id = m.sender_id
       where m.chat_id = p_chat and m.deleted_at is null
         and (m.expires_at is null or m.expires_at > now())
         and (p_before is null or m.id < p_before)
       order by m.id desc limit v_limit
    ) x;

  elsif p_section = 'notifications' then
    select coalesce(jsonb_agg(to_jsonb(x) order by x.id desc), '[]'::jsonb) into v_rows
    from (
      select n.id, n.kind, n.created_at, n.read, n.post_id,
             actor.display_name as actor_name, actor.username as actor_username
        from public.notifications n
        left join public.profiles actor on actor.id = n.actor_id
       where n.user_id = v.target_profile
         and (p_before is null or n.id < p_before)
       order by n.id desc limit v_limit
    ) x;

  elsif p_section <> 'profile' then
    raise exception 'bad_section';
  end if;

  return jsonb_build_object('expired', false, 'profile', v_profile,
    'section', p_section, 'rows', v_rows);
end;
$$;

revoke all on function public.owner_view_as_start(uuid, text),
  public.owner_view_as_touch(uuid), public.owner_view_as_end(uuid, text),
  public.owner_view_as_read(uuid, text, uuid, bigint, integer) from public, anon;
grant execute on function public.owner_view_as_start(uuid, text),
  public.owner_view_as_touch(uuid), public.owner_view_as_end(uuid, text),
  public.owner_view_as_read(uuid, text, uuid, bigint, integer) to authenticated;
