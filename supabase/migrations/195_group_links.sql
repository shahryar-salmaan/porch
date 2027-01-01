begin;
-- 195: Links to groups (Groups with a page, and group chats further down).
-- A link to a group opens for everybody: porch.bd/g/name, also without an account, with a button to join Porch.
-- It tells the group's name, cover, how many people are in it and, for a public group, what it is about.
-- Never in it: who is in it, posts, rules or the join question. A private group gives only its name, cover and number.
-- The rule web.pages (0 closes all public pages) closes these too. A name nobody has gets the same empty answer.
-- Safe to run again.
set local lock_timeout = '2s';
create or replace function public.public_group(p_slug text)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object('slug', c.slug, 'name', c.name, 'cover_url', c.cover_url, 'private', c.privacy = 'private',
    'description', case when c.privacy = 'public' then c.description else '' end,
    'members', (select count(*) from public.community_members m where m.community_id = c.id and m.status = 'member'))
  from public.communities c
  where c.slug = lower(p_slug) and public.rule('web.pages') <> 0;
$$;
revoke all on function public.public_group(text) from public;
grant execute on function public.public_group(text) to anon, authenticated;
-- Group chats: porch.bd/j/<secret>. There is no link until somebody in the chat makes one, and it can't be guessed. Who opens it
-- sees only the chat's name, picture and number of people, never a name or a word from it. Joining needs an account. When an
-- admin approves new people (chats.add_approval), or had removed this person, an admin says yes first.
create table if not exists porch_private.group_links (
  chat_id uuid primary key references public.chats (id) on delete cascade,
  code text unique check (code ~ '^[a-f0-9]{20}$'),     -- null: an admin stopped it
  made_by uuid references public.profiles (id) on delete set null,
  created_at timestamptz not null default now()
);
alter table porch_private.group_links enable row level security;
revoke all on porch_private.group_links from public, anon, authenticated;
-- who an admin took out: a link doesn't let them straight back in
create table if not exists porch_private.group_removed (
  chat_id uuid not null references public.chats (id) on delete cascade,
  profile_id uuid not null references public.profiles (id) on delete cascade,
  primary key (chat_id, profile_id)
);
create index if not exists group_removed_person on porch_private.group_removed (profile_id);
alter table porch_private.group_removed enable row level security;
revoke all on porch_private.group_removed from public, anon, authenticated;

do $$
declare d text; n text;
begin
  d := replace(pg_get_functiondef('public.remove_group_member(uuid, uuid)'::regprocedure), chr(13), '');
  if position('group_removed' in d) = 0 then
    n := replace(d, 'if v_gone > 0 then', 'if v_gone > 0 then
    insert into porch_private.group_removed (chat_id, profile_id) values (p_chat, p_profile) on conflict do nothing;');
    if n = d then raise exception 'migration 195: remove_group_member looks different'; end if;
    execute n;
  end if;
end $$;

/** The chat's link, for its members: '' when nobody made one, null when an admin stopped it. */
create or replace function public.group_link(p_chat uuid)
returns text language plpgsql stable security definer set search_path = '' as $$
declare v porch_private.group_links;
begin
  if not public.in_chat(p_chat) then raise exception 'not_allowed'; end if;
  select * into v from porch_private.group_links where chat_id = p_chat;
  if not found then return ''; end if;
  return v.code;
end $$;

/** Makes the link, or gives the one there is. After an admin stopped it only an admin makes a new one (another secret). */
create or replace function public.make_group_link(p_chat uuid)
returns text language plpgsql security definer set search_path = '' as $$
declare v porch_private.group_links; v_code text;
begin
  if public.is_banned() or not public.in_chat(p_chat) or not exists (select 1 from public.chats where id = p_chat and kind = 'group') then raise exception 'not_allowed'; end if;
  if public.is_restricted(public.me(), 'messages') then raise exception 'restricted: no messages'; end if;
  perform 1 from public.chats where id = p_chat for update;
  select * into v from porch_private.group_links where chat_id = p_chat;
  if v.code is not null then return v.code; end if;
  if v.chat_id is not null and not public.is_group_admin(p_chat) then raise exception 'link_stopped'; end if;
  v_code := left(replace(gen_random_uuid()::text, '-', ''), 10) || right(replace(gen_random_uuid()::text, '-', ''), 10);
  insert into porch_private.group_links as l (chat_id, code, made_by) values (p_chat, v_code, public.me())
  on conflict (chat_id) do update set code = excluded.code, made_by = excluded.made_by, created_at = now();
  return v_code;
end $$;

/** An admin stops the link: the one that was sent around does nothing any more. */
create or replace function public.stop_group_link(p_chat uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  insert into porch_private.group_links as l (chat_id, code, made_by) values (p_chat, null, public.me()) on conflict (chat_id) do update set code = null;
end $$;

/** What the link opens, also without an account. */
create or replace function public.public_chat_link(p_code text)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('code', l.code, 'name', c.name, 'avatar_url', c.avatar_url, 'approval', c.add_approval,
    'members', (select count(*) from public.chat_members m where m.chat_id = c.id))
  from porch_private.group_links l join public.chats c on c.id = l.chat_id
  where l.code = lower(p_code) and public.rule('web.pages') <> 0;
$$;

/** Joining with the link: {chat, state}, state "in" (already or now) or "asked" (an admin decides). */
create or replace function public.join_group_link(p_code text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_chat uuid; v_me uuid := public.me(); v_asks boolean;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select chat_id into v_chat from porch_private.group_links where code = lower(p_code);
  if v_chat is null then raise exception 'link_stopped'; end if;
  if exists (select 1 from public.chat_members where chat_id = v_chat and profile_id = v_me) then return jsonb_build_object('chat', v_chat, 'state', 'in'); end if;
  if public.is_restricted(v_me, 'messages') then raise exception 'restricted: no messages'; end if;
  select add_approval into v_asks from public.chats where id = v_chat for update;
  -- removed before, or blocked by an admin (or the other way round): an admin says yes first, and nobody learns why
  v_asks := v_asks or exists (select 1 from porch_private.group_removed where chat_id = v_chat and profile_id = v_me)
    or exists (select 1 from public.chat_members m where m.chat_id = v_chat and m.role = 'admin' and public.blocked_either(m.profile_id, v_me));
  if (select count(*) from public.chat_members where chat_id = v_chat)
     + (select count(*) from porch_private.group_invites where chat_id = v_chat and not taken_back and profile_id <> v_me) >= 100 then raise exception 'too_many'; end if;
  if not v_asks then
    delete from porch_private.group_invites where chat_id = v_chat and profile_id = v_me;
    insert into public.chat_members (chat_id, profile_id) values (v_chat, v_me) on conflict do nothing;
    perform public.chat_event(v_chat, v_me, public.pname(v_me) || ' joined with the link');
    return jsonb_build_object('chat', v_chat, 'state', 'in');
  end if;
  if exists (select 1 from porch_private.group_invites where chat_id = v_chat and profile_id = v_me and answer = 'asked') then return jsonb_build_object('state', 'asked'); end if;
  perform pg_advisory_xact_lock(hashtextextended('group_invites:' || v_me, 0));
  if (select count(*) from porch_private.group_invites where invited_by = v_me and created_at > now() - interval '1 day') >= public.rule('groups.invites_per_day') then
    raise exception 'rate_limited' using hint = 'invitations';
  end if;
  insert into porch_private.group_invites as i (chat_id, profile_id, invited_by, answer) values (v_chat, v_me, v_me, 'asked')
  on conflict (chat_id, profile_id) do update set answer = 'asked', taken_back = false, invited_by = v_me, created_at = now();
  return jsonb_build_object('state', 'asked');
end $$;

/** Once somebody is back in, that they were removed before is forgotten. */
create or replace function porch_private.back_in_group()
returns trigger language plpgsql security definer set search_path = '' as $$
begin delete from porch_private.group_removed where chat_id = new.chat_id and profile_id = new.profile_id; return null; end $$;
revoke all on function porch_private.back_in_group() from public, anon, authenticated;
drop trigger if exists back_in_group on public.chat_members;
create trigger back_in_group after insert on public.chat_members for each row execute function porch_private.back_in_group();

revoke all on function public.group_link(uuid), public.make_group_link(uuid), public.stop_group_link(uuid), public.join_group_link(text), public.public_chat_link(text) from public, anon;
grant execute on function public.group_link(uuid), public.make_group_link(uuid), public.stop_group_link(uuid), public.join_group_link(text), public.public_chat_link(text) to authenticated;
grant execute on function public.public_chat_link(text) to anon;

notify pgrst, 'reload schema';
commit;
