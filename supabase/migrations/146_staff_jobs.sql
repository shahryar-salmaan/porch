-- 146: more staff roles, one for each job, and single powers per person.
--   safety     (Safety lead)       a moderator who can also ban for good
--   verifier   (Badge reviewer)    badge requests, rechecks and Porch's badges
--   community  (Community manager) messages to everyone, badges, how much a post shows
--   bots       (Bot reviewer)      requests of bots to post and read the feed
-- The owner can give one person a power beside their role, or take one of the role's away.
-- What only the owner does (investigations, "See as them", IDs, coins, the staff badge, names of who is
-- active or calls the most) asks for the owner role itself, so no power given here ever opens it.
-- Safe to run more than once.

alter table public.staff_roles drop constraint if exists staff_roles_role_check;
alter table public.staff_roles add constraint staff_roles_role_check
  check (role in ('owner', 'admin', 'safety', 'moderator', 'verifier', 'community', 'bots', 'support'));
alter table public.staff_roles add column if not exists extra text[] not null default '{}';
alter table public.staff_roles add column if not exists without text[] not null default '{}';

-- Who stands above whom: nobody can suspend, ban or restrict staff of the same height or higher.
create or replace function public.staff_rank(p_role text)
returns int language sql immutable set search_path = public as $$
  select case p_role when 'owner' then 4 when 'admin' then 3 when 'safety' then 2 when 'moderator' then 2
    when 'verifier' then 1 when 'community' then 1 when 'bots' then 1 when 'support' then 1 else 0 end;
$$;

create or replace function public.role_permissions(p_role text)
returns text[] language sql immutable set search_path = public as $$
  select case p_role
    when 'owner' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'roles.manage_admins', 'verification.review', 'reports.view',
                            'reports.resolve', 'content.remove', 'bots.review', 'audit.view', 'platform.config',
                            'users.restrict', 'content.boost', 'badges.manage', 'announce.send']
    when 'admin' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'verification.review', 'reports.view', 'reports.resolve',
                            'content.remove', 'bots.review', 'audit.view', 'users.restrict', 'content.boost', 'badges.manage',
                            'announce.send']
    when 'safety' then array['stats.view', 'users.view', 'users.suspend', 'users.ban', 'roles.view', 'reports.view',
                             'reports.resolve', 'content.remove', 'users.restrict']
    when 'moderator' then array['stats.view', 'users.view', 'users.suspend', 'roles.view', 'reports.view',
                                'reports.resolve', 'content.remove', 'users.restrict']
    when 'verifier' then array['stats.view', 'users.view', 'roles.view', 'verification.review', 'badges.manage']
    when 'community' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'content.boost', 'badges.manage', 'announce.send']
    when 'bots' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'bots.review']
    when 'support' then array['stats.view', 'users.view', 'roles.view', 'reports.view']
    else array[]::text[] end;
$$;

-- The powers that can be given to one person beside their role. Not here, so only with the role itself:
-- email addresses, the audit log, choosing staff and Porch's settings.
create or replace function porch_private.powers_to_give()
returns text[] language sql immutable set search_path = '' as $$
  select array['reports.view', 'reports.resolve', 'content.remove', 'users.restrict', 'users.suspend', 'users.ban',
               'verification.review', 'badges.manage', 'content.boost', 'bots.review', 'announce.send'];
$$;

-- What somebody may really do: their role's powers, those given beside it, less those taken away.
create or replace function porch_private.staff_powers(p_role text, p_extra text[], p_without text[])
returns text[] language sql immutable set search_path = '' as $$
  select coalesce(array_agg(distinct x), '{}') from (
    select unnest(public.role_permissions(p_role)) x
    union select unnest(p_extra) where p_role is not null) a
   where p_role = 'owner' or not x = any (p_without);
$$;
revoke execute on function porch_private.powers_to_give(), porch_private.staff_powers(text, text[], text[]) from public, anon, authenticated;

-- Asked very often (privacy rules use it): one row of a tiny table.
create or replace function public.has_perm(p text)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce((
    select s.role = 'owner' and p = any (public.role_permissions('owner'))
        or s.role <> 'owner' and not p = any (s.without) and (p = any (s.extra) or p = any (public.role_permissions(s.role)))
      from public.staff_roles s where s.owner_id = auth.uid() and public.staff_role() is not null), false);
$$;

create or replace function public.my_staff()
returns json language sql stable security definer set search_path = public as $$
  select json_build_object('role', public.staff_role(), 'permissions', coalesce(
    (select porch_private.staff_powers(s.role, s.extra, s.without) from public.staff_roles s
      where s.owner_id = auth.uid() and public.staff_role() is not null), '{}'));
$$;

-- Give, change or take away a staff role. A new role starts with its usual powers.
create or replace function public.set_staff_role(p_profile uuid, p_role text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_target uuid := (select owner_id from public.profile_owners where profile_id = p_profile);
  v_current text;
begin
  if v_target is null then raise exception 'not_a_person'; end if;
  if v_target = auth.uid() then raise exception 'cannot_change_own_role'; end if;
  if p_role is not null and (p_role = 'owner' or public.staff_rank(p_role) = 0) then raise exception 'bad_role'; end if;
  select role into v_current from public.staff_roles where owner_id = v_target;
  if v_current = 'owner' then raise exception 'cannot_change_owner'; end if;
  if coalesce(p_role, '') = 'admin' or coalesce(v_current, '') = 'admin' then
    if not public.has_perm('roles.manage_admins') then raise exception 'not_allowed'; end if;
  elsif not public.has_perm('roles.manage') then
    raise exception 'not_allowed';
  end if;
  -- nobody gives powers they don't have themselves
  if exists (select 1 from unnest(public.role_permissions(p_role)) x where not public.has_perm(x)) then raise exception 'not_allowed'; end if;
  if v_current is not distinct from p_role then return; end if;
  if p_role is null then
    delete from public.staff_roles where owner_id = v_target;
  else
    insert into public.staff_roles (owner_id, role, granted_by) values (v_target, p_role, auth.uid())
    on conflict (owner_id) do update set role = excluded.role, granted_by = excluded.granted_by, granted_at = now(), extra = '{}', without = '{}';
  end if;
  perform public.audit('staff.role_changed', p_profile, jsonb_build_object('from', v_current, 'to', p_role));
end;
$$;

-- The owner chooses the powers of one person on the team. p_powers is everything they may do from now on;
-- null brings back the usual ones of their role.
create or replace function public.set_staff_powers(p_profile uuid, p_powers text[])
returns void language plpgsql security definer set search_path = public as $$
declare
  v_target uuid := (select owner_id from public.profile_owners where profile_id = p_profile);
  s public.staff_roles;
  v_usual text[];
  v_extra text[]; v_without text[];
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  select * into s from public.staff_roles where owner_id = v_target for update;
  if s.owner_id is null then raise exception 'not_staff'; end if;
  if s.role = 'owner' then raise exception 'cannot_change_owner'; end if;
  v_usual := public.role_permissions(s.role);
  if p_powers is null then v_extra := '{}'; v_without := '{}';
  else
    if array_position(p_powers, null) is not null then raise exception 'bad_power'; end if;
    select coalesce(array_agg(distinct x), '{}') into v_extra from unnest(p_powers) x where not x = any (v_usual);
    if exists (select 1 from unnest(v_extra) x where not x = any (porch_private.powers_to_give())) then raise exception 'bad_power'; end if;
    -- seeing the team and the numbers comes with being staff
    select coalesce(array_agg(x), '{}') into v_without from unnest(v_usual) x where not x = any (p_powers) and x not in ('roles.view', 'stats.view', 'users.view');
  end if;
  update public.staff_roles set extra = v_extra, without = v_without where owner_id = v_target;
  perform public.audit('staff.powers_changed', p_profile, jsonb_build_object('role', s.role, 'given', v_extra, 'taken', v_without));
end;
$$;

-- The team with what each one may do (staff_list, which older apps use, stays as it is).
create or replace function public.staff_team()
returns json language plpgsql stable security definer set search_path = public as $$
begin
  if not public.has_perm('roles.view') then raise exception 'not_allowed'; end if;
  return coalesce((
    select json_agg(json_build_object('profile_id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url,
             'role', s.role, 'granted_at', s.granted_at, 'granted_by_username', gp.username,
             'custom', s.extra <> '{}' or s.without <> '{}',
             'usual', public.role_permissions(s.role), 'permissions', porch_private.staff_powers(s.role, s.extra, s.without))
             order by public.staff_rank(s.role) desc, s.granted_at)
      from public.staff_roles s
      join public.profile_owners po on po.owner_id = s.owner_id and po.is_main
      join public.profiles p on p.id = po.profile_id
      left join public.profile_owners gpo on gpo.owner_id = s.granted_by and gpo.is_main
      left join public.profiles gp on gp.id = gpo.profile_id), '[]');
end;
$$;

-- Bots waiting for an answer, for the bot reviewer: never who made them (that would show which profiles share an account).
create or replace function public.bot_requests()
returns json language plpgsql stable security definer set search_path = public as $$
begin
  if not public.has_perm('bots.review') then raise exception 'not_allowed'; end if;
  return coalesce((
    select json_agg(json_build_object('profile_id', b.profile_id, 'can_post', b.can_post, 'can_read', b.can_read, 'request_note', b.request_note,
             'created_at', b.created_at, 'profile', json_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url))
             order by b.created_at)
      from public.bots b join public.profiles p on p.id = b.profile_id
     where b.can_post = 'requested' or b.can_read = 'requested'), '[]');
end;
$$;

revoke execute on function public.set_staff_powers(uuid, text[]), public.staff_team(), public.bot_requests() from public, anon;
grant execute on function public.set_staff_powers(uuid, text[]), public.staff_team(), public.bot_requests() to authenticated;

-- Messages to everyone: a power of its own now, no longer "admin or higher".
do $$
declare f regprocedure; d text; n text;
begin
  foreach f in array array['public.send_broadcast(text,text,text)'::regprocedure, 'public.admin_broadcasts(int)'::regprocedure] loop
    d := pg_get_functiondef(f);
    if d like '%has_perm(''announce.send'')%' then continue; end if;
    n := replace(d, 'public.staff_rank(public.staff_role()) < 3', 'not public.has_perm(''announce.send'')');
    if n = d then raise exception 'migration 146: % looks different', f; end if;
    execute n;
  end loop;
end $$;

notify pgrst, 'reload schema';
