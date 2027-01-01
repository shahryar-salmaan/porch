-- Porch 155: rules for names (the owner's wish). Safe to run more than once.
--  1. Usernames nobody can take: the words are in porch_private.reserved_words; the owner changes them in the staff
--     tools (Rules). They count with dots, dashes and up to three numbers behind them too ("ad.min1"). Those who
--     already have one keep it until the owner changes it.
--  2. How often a username and a name can be changed: rules (names.*), so the owner can change the numbers.
--  3. A username someone gave up can't be taken by somebody else for a while; they themselves can go back to it.
-- The trigger decides, so older apps can't go around it. The owner role is free of all three.
begin;

create table if not exists porch_private.reserved_words (
  word text primary key check (word ~ '^[a-z0-9]{2,20}$'),
  anywhere boolean not null default false,       -- also in the middle of a longer username
  added_by uuid, added_at timestamptz not null default now()
);
create table if not exists porch_private.name_changes (
  id bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  old_username text,                             -- null: the name was changed; which name it was isn't kept
  changed_at timestamptz not null default now()
);
create index if not exists name_changes_profile_idx on porch_private.name_changes (profile_id, changed_at desc);
create index if not exists name_changes_old_idx on porch_private.name_changes (old_username) where old_username is not null;
alter table porch_private.reserved_words enable row level security;
alter table porch_private.name_changes enable row level security;
revoke all on porch_private.reserved_words, porch_private.name_changes from public, anon, authenticated;

insert into porch_private.reserved_words (word, anywhere)
select w, w = 'porch' from unnest(array[
  'porch', 'admin', 'admins', 'administrator', 'mod', 'mods', 'moderator', 'moderators', 'owner', 'founder', 'ceo', 'staff', 'staffs', 'team', 'official',
  'support', 'help', 'helpdesk', 'helpcenter', 'service', 'customerservice', 'security', 'safety', 'verified', 'verify', 'verification', 'system', 'root', 'bot', 'bots',
  'username', 'user', 'users', 'name', 'yourname', 'yourusername', 'me', 'you', 'someone', 'somebody', 'nobody', 'anyone', 'everyone', 'everybody', 'all', 'here',
  'channel', 'group', 'groups', 'friend', 'friends', 'member', 'members', 'anonymous', 'unknown', 'guest', 'deleted', 'deleteduser', 'null', 'undefined', 'none', 'test',
  'home', 'login', 'signin', 'signup', 'register', 'logout', 'account', 'accounts', 'password', 'settings', 'profile', 'notifications', 'notification', 'messages', 'message',
  'chat', 'chats', 'post', 'posts', 'story', 'stories', 'search', 'explore', 'apps', 'games', 'shop', 'coins', 'wallet', 'pay', 'payment', 'payments', 'bank',
  'about', 'terms', 'privacy', 'legal', 'contact', 'info', 'mail', 'email', 'news', 'press', 'jobs', 'ads', 'api', 'www', 'web', 'website', 'app', 'download', 'developer', 'developers',
  'bangladesh', 'government', 'police', 'army', 'primeminister', 'president']) w
where not exists (select 1 from porch_private.reserved_words);   -- a second run must not bring back what the owner took off

create or replace function porch_private.is_reserved(p_username text)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from porch_private.reserved_words r, (select regexp_replace(lower(p_username), '[^a-z0-9]', '', 'g') as plain) u
                  where r.word = u.plain or r.word = regexp_replace(u.plain, '\d{1,3}$', '') or (r.anywhere and strpos(u.plain, r.word) > 0));
$$;
/** Given up by somebody else a short while ago. */
create or replace function porch_private.username_held(p_username text, p_profile uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from porch_private.name_changes c where c.old_username = p_username and c.profile_id is distinct from p_profile
                    and c.changed_at > now() - make_interval(days => public.rule('names.username_hold_days')));
$$;
/** From when this profile can change its username or its name again; null: now. */
create or replace function porch_private.name_free_at(p_profile uuid, p_username boolean)
returns timestamptz language sql stable security definer set search_path = '' as $$
  select x.at from (
    select case when p_username then
      (select max(c.changed_at) + make_interval(days => public.rule('names.username_days')) from porch_private.name_changes c
        where c.profile_id = p_profile and c.old_username is not null)
    when public.rule('names.name_times') > 0 then
      (select c.changed_at + make_interval(days => public.rule('names.name_days')) from porch_private.name_changes c
        where c.profile_id = p_profile and c.old_username is null order by c.changed_at desc offset public.rule('names.name_times') - 1 limit 1)
    end as at) x where x.at > now();
$$;

create or replace function porch_private.name_rules()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_uid uuid := auth.uid(); v_owner boolean; v_mine boolean;
begin
  if tg_op = 'UPDATE' and new.username = old.username and new.display_name is not distinct from old.display_name then return new; end if;
  v_owner := v_uid is not null and exists (select 1 from public.staff_roles s where s.owner_id = v_uid and s.role = 'owner');
  if v_owner or (tg_op = 'UPDATE' and v_uid is null) then return new; end if;
  if tg_op = 'INSERT' or new.username <> old.username then
    if porch_private.is_reserved(new.username) then raise exception 'username_reserved'; end if;
    if porch_private.username_held(new.username, new.id) then raise exception 'username_taken'; end if;
  end if;
  if tg_op = 'INSERT' or new.is_bot then return new; end if;
  v_mine := exists (select 1 from public.profile_owners o where o.profile_id = new.id and o.owner_id = v_uid);
  if not v_mine then return new; end if;   -- the staff's own tools have their own rules
  if new.username <> old.username then
    if porch_private.name_free_at(new.id, true) is not null then raise exception 'username_too_soon'; end if;
    insert into porch_private.name_changes (profile_id, old_username) values (new.id, old.username);
  end if;
  if new.display_name is distinct from old.display_name then
    if porch_private.name_free_at(new.id, false) is not null then raise exception 'name_too_soon'; end if;
    insert into porch_private.name_changes (profile_id) values (new.id);
  end if;
  return new;
end $$;
drop trigger if exists name_rules on public.profiles;
create trigger name_rules before insert or update of username, display_name on public.profiles
  for each row execute function porch_private.name_rules();

-- while typing: 'ok', 'bad_username' or 'taken' (reserved and held ones too: every version of the apps knows that word)
create or replace function public.username_status(p_username text)
returns text language plpgsql stable security definer set search_path = 'public' as $$
declare v text := lower(trim(p_username));
begin
  if not public.valid_username(v) or v ~ 'bot$' then return 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v) then return 'taken'; end if;
  if exists (select 1 from public.staff_roles where owner_id = auth.uid() and role = 'owner') then return 'ok'; end if;
  if porch_private.is_reserved(v) or porch_private.username_held(v, public.me()) then return 'taken'; end if;
  return 'ok';
end $$;

/** For Edit profile: the rules, and from when this profile can change them again. */
create or replace function public.my_name_rules()
returns jsonb language sql stable security definer set search_path = '' as $$
  select case when exists (select 1 from public.staff_roles where owner_id = auth.uid() and role = 'owner') then '{}'::jsonb else
    jsonb_strip_nulls(jsonb_build_object('username_days', public.rule('names.username_days'), 'name_times', public.rule('names.name_times'), 'name_days', public.rule('names.name_days'),
      'username_from', porch_private.name_free_at(public.me(), true), 'name_from', porch_private.name_free_at(public.me(), false))) end;
$$;

/** The owner's list, with who has such a username already. */
create or replace function public.reserved_words()
returns table (word text, anywhere boolean, used_by text[]) language plpgsql stable security definer set search_path = '' as $$
begin
  if not public.has_perm('platform.config') then raise exception 'not_allowed'; end if;
  return query
    with p as materialized (select x.username::text as username, regexp_replace(x.username, '[^a-z0-9]', '', 'g') as plain from public.profiles x)
    select r.word, r.anywhere, coalesce((select array_agg(u.username order by u.username) from (select p.username from p
        where r.word = p.plain or r.word = regexp_replace(p.plain, '\d{1,3}$', '') or (r.anywhere and strpos(p.plain, r.word) > 0) order by 1 limit 5) u), '{}')
      from porch_private.reserved_words r order by r.word;
end $$;

create or replace function public.set_reserved_word(p_word text, p_on boolean, p_anywhere boolean default false)
returns void language plpgsql security definer set search_path = '' as $$
declare v text := regexp_replace(lower(coalesce(p_word, '')), '[^a-z0-9]', '', 'g');
begin
  if not public.has_perm('platform.config') then raise exception 'not_allowed'; end if;
  if v !~ '^[a-z0-9]{2,20}$' or (p_on and p_anywhere and length(v) < 4) then raise exception 'bad_word'; end if;
  if p_on then
    insert into porch_private.reserved_words (word, anywhere, added_by) values (v, coalesce(p_anywhere, false), auth.uid())
    on conflict (word) do update set anywhere = excluded.anywhere;
  else
    delete from porch_private.reserved_words where word = v;
    if not found then return; end if;
  end if;
  perform public.audit(case when p_on then 'username.reserved' else 'username.released' end, null, jsonb_strip_nulls(jsonb_build_object('word', v, 'anywhere', case when p_on and p_anywhere then true end)));
end $$;

do $$
declare d text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if d not like '%names.username_days%' then
    if position('    ('||chr(39)||'bots.on'||chr(39) in d) = 0 then raise exception 'migration 155: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', '    -- 155: names
    (''names.username_days'',       ''Names'',        ''Days between two username changes'', ''0 = no limit. The first change is always free.'', 30, 0, 365),
    (''names.name_times'',          ''Names'',        ''Name changes in that time'',         ''How often someone can change their name in the days below. 0 = no limit.'', 2, 0, 100),
    (''names.name_days'',           ''Names'',        ''Days those name changes count'',     '''', 14, 1, 365),
    (''names.username_hold_days'',  ''Names'',        ''Days an old username is kept'',      ''Nobody else can take it in that time, so nobody can pretend to be them. 0 = free at once.'', 30, 0, 365),
    (''bots.on''');
  end if;
  d := replace(pg_get_functiondef('porch_private.tidy_daily()'::regprocedure), chr(13), '');
  if d not like '%name_changes%' then
    if position('  delete from porch_private.bot_events' in d) = 0 then raise exception 'migration 155: tidy_daily looks different'; end if;
    execute replace(d, '  delete from porch_private.bot_events', '  delete from porch_private.name_changes where changed_at < now() - make_interval(days =>
    greatest(public.rule(''names.username_days''), public.rule(''names.name_days''), public.rule(''names.username_hold_days'')));
  delete from porch_private.bot_events');
  end if;
end $$;

revoke all on function porch_private.is_reserved(text), porch_private.username_held(text, uuid), porch_private.name_free_at(uuid, boolean), porch_private.name_rules(),
  porch_private.rule_catalog(), porch_private.tidy_daily() from public, anon, authenticated;
revoke all on function public.my_name_rules(), public.reserved_words(), public.set_reserved_word(text, boolean, boolean) from public, anon;
grant execute on function public.my_name_rules(), public.reserved_words(), public.set_reserved_word(text, boolean, boolean) to authenticated;
notify pgrst, 'reload schema';

commit;
