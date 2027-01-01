-- 186: group chats have a creator, and an admin can stop being one.
-- Before, any admin could take out the person who made the group, and nobody could give up being an admin,
-- even with other admins there. Now:
--   * the creator is always an admin; nobody can remove them or take that away
--   * only the creator can remove another admin or take their admin role (bots: any admin)
--   * the creator can make somebody else the creator; when they leave, the longest-standing admin is next
--   * an admin can step down by themselves; the creator has to choose somebody else first
-- Older apps go on working: they see the creator as an admin. Safe to run again.
begin;

alter table public.chat_members add column if not exists creator boolean not null default false;
create unique index if not exists chat_members_one_creator on public.chat_members (chat_id) where creator;

-- Who is next: an admin before a member, then who has been there the longest. Never a bot.
create or replace function porch_private.next_group_creator(p_chat uuid)
returns bigint language sql stable security definer set search_path = '' as $$
  select m.id from public.chat_members m
   where m.chat_id = p_chat and not exists (select 1 from public.bots b where b.profile_id = m.profile_id)
   order by m.role = 'admin' desc, m.joined_at, m.id limit 1
$$;
revoke all on function porch_private.next_group_creator(uuid) from public, anon, authenticated;

-- groups there already: who made it, if they are still in it; else who is next
update public.chat_members m set creator = true, role = 'admin'
  from public.chats c
 where c.kind = 'group' and not exists (select 1 from public.chat_members x where x.chat_id = c.id and x.creator)
   and m.chat_id = c.id
   and m.id = coalesce((select x.id from public.chat_members x where x.chat_id = c.id and x.profile_id = c.created_by
                         and not exists (select 1 from public.bots b where b.profile_id = x.profile_id)),
                       porch_private.next_group_creator(c.id));

create or replace function public.create_group(p_name text, p_members uuid[])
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
  insert into public.chat_members (chat_id, profile_id, role, creator) values (v_id, v_me, 'admin', true);
  foreach v_p in array coalesce(p_members, '{}') loop
    if public.can_reach(v_me, v_p) then
      insert into public.chat_members (chat_id, profile_id) values (v_id, v_p) on conflict do nothing;
    end if;
  end loop;
  perform public.chat_event(v_id, v_me, public.pname(v_me) || ' created the group');
  return v_id;
end;
$$;

-- May the profile in use remove this member, or take their admin role? Says no by raising. One change at a time per group.
create or replace function porch_private.check_group_power(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v public.chat_members;
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  perform 1 from public.chats where id = p_chat for update;
  -- asked again, now that nobody else can change it: they may just have lost it
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  select * into v from public.chat_members where chat_id = p_chat and profile_id = p_profile;
  if v.creator then raise exception 'protected_creator'; end if;
  if v.role = 'admin' and not exists (select 1 from public.bots b where b.profile_id = p_profile)
     and exists (select 1 from public.chat_members where chat_id = p_chat and creator and profile_id <> public.me()) then
    raise exception 'needs_creator';
  end if;
end;
$$;
revoke all on function porch_private.check_group_power(uuid, uuid) from public, anon, authenticated;

create or replace function public.remove_group_member(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_gone int;
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_profile = public.me() then raise exception 'use leave instead'; end if;
  perform porch_private.check_group_power(p_chat, p_profile);
  delete from public.chat_members where chat_id = p_chat and profile_id = p_profile;
  get diagnostics v_gone = row_count;
  if v_gone > 0 then
    perform public.chat_event(p_chat, public.me(), public.pname(public.me()) || ' removed ' || public.pname(p_profile));
  end if;
end;
$$;

create or replace function public.set_group_admin(p_chat uuid, p_profile uuid, p_admin boolean)
returns void language plpgsql security definer set search_path = public as $$
declare v_changed int; v_me uuid := public.me();
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if p_admin is null then raise exception 'not_allowed'; end if;
  if p_profile = v_me and not p_admin then
    perform 1 from public.chats where id = p_chat for update;
    if exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = v_me and creator) then raise exception 'hand_over_first'; end if;
    if not exists (select 1 from public.chat_members m where m.chat_id = p_chat and m.role = 'admin' and m.profile_id <> v_me
                     and not exists (select 1 from public.bots b where b.profile_id = m.profile_id)) then raise exception 'last_group_admin'; end if;
  elsif not p_admin then
    perform porch_private.check_group_power(p_chat, p_profile);
  end if;
  update public.chat_members set role = case when p_admin then 'admin' else 'member' end
   where chat_id = p_chat and profile_id = p_profile and role <> case when p_admin then 'admin' else 'member' end;
  get diagnostics v_changed = row_count;
  if v_changed > 0 then
    perform public.chat_event(p_chat, v_me, public.pname(v_me)
      || case when p_admin then ' made ' || public.pname(p_profile) || ' an admin'
              when p_profile = v_me then ' is no longer an admin'
              else ' removed ' || public.pname(p_profile) || ' as an admin' end);
  end if;
end;
$$;

-- The creator makes somebody else the creator, and stays an admin.
create or replace function public.make_group_creator(p_chat uuid, p_profile uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  perform 1 from public.chats where id = p_chat for update;
  if not exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = v_me and creator) then raise exception 'needs_creator'; end if;
  if p_profile = v_me then return; end if;
  if not exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = p_profile)
     or exists (select 1 from public.bots where profile_id = p_profile) then raise exception 'not_allowed'; end if;
  update public.chat_members set creator = false where chat_id = p_chat and creator;
  update public.chat_members set creator = true, role = 'admin' where chat_id = p_chat and profile_id = p_profile;
  perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' made ' || public.pname(p_profile) || ' the group creator');
end;
$$;
revoke all on function public.make_group_creator(uuid, uuid) from public, anon;
grant execute on function public.make_group_creator(uuid, uuid) to authenticated;

-- A group always keeps a person as an admin, and a creator: also when they leave or their account is deleted.
create or replace function public.chat_keep_admin()
returns trigger language plpgsql security definer set search_path to 'public' as $$
begin
  if old.creator then
    update public.chat_members set creator = true, role = 'admin'
     where id = porch_private.next_group_creator(old.chat_id)
       and not exists (select 1 from public.chat_members x where x.chat_id = old.chat_id and x.creator);
  end if;
  if old.role = 'admin' and not exists (
    select 1 from public.chat_members cm where cm.chat_id = old.chat_id and cm.role = 'admin'
       and not exists (select 1 from public.bots b where b.profile_id = cm.profile_id)) then
    update public.chat_members set role = 'admin'
     where id = (select cm.id from public.chat_members cm where cm.chat_id = old.chat_id
                  order by exists (select 1 from public.bots b where b.profile_id = cm.profile_id), cm.joined_at limit 1);
  end if;
  return null;
end $$;

create or replace function public.leave_chat(p_chat uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); v_mine public.chat_members; v_next uuid;
begin
  select * into v_mine from public.chat_members where chat_id = p_chat and profile_id = v_me;
  if not found then return; end if;
  if (select kind from public.chats where id = p_chat) = 'direct' then
    update public.chat_members set hidden = true where chat_id = p_chat and profile_id = v_me;
    return;
  end if;
  perform 1 from public.chats where id = p_chat for update;
  select * into v_mine from public.chat_members where chat_id = p_chat and profile_id = v_me;
  delete from public.chat_members where chat_id = p_chat and profile_id = v_me;   -- chat_keep_admin finds who is next
  if not exists (select 1 from public.chat_members where chat_id = p_chat) then
    delete from public.chats where id = p_chat;
    return;
  end if;
  perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' left the group');
  if v_mine.creator then
    select profile_id into v_next from public.chat_members where chat_id = p_chat and creator;
    if v_next is not null then perform public.chat_event(p_chat, v_next, public.pname(v_next) || ' is the group creator now'); end if;
  end if;
end;
$$;

commit;
notify pgrst, 'reload schema';
