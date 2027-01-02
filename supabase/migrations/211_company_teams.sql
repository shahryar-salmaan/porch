-- 211: a company's logo beside the name of the people who work there, like on X (the owner's wish, 2 Jan 2027).
--  * A page with a tick (business, news, organization, government, official) has a team. It invites people, they say yes,
--    and the page's picture stands beside their name. However many people it likes.
--  * The "Porch Staff" tick is gone: staff have a tick of their own like everyone, and Porch's logo from Porch's page.
--    Only the OWNER role invites there, only people in the staff, one profile per account (two would hint they are the same person).
--  * The logo travels with what people wear from the shop (profile_looks), which the apps ask for already: no new requests.
--  * The plain blue tick ('person') is given again: for anyone whose work can be checked with a link.
-- Safe to run more than once.
begin;
set local lock_timeout = '5s';

create table if not exists porch_private.page_team (
  page_id     uuid not null references public.profiles (id) on delete cascade,
  person_id   uuid not null references public.profiles (id) on delete cascade,
  invited_at  timestamptz not null default now(),
  joined_at   timestamptz,          -- null: not answered yet
  declined_at timestamptz,          -- never told to the page: it goes on reading "waiting"
  hidden      boolean not null default false,   -- taken off the page's list; the "no" is remembered
  primary key (page_id, person_id)
);
create unique index if not exists page_team_one_logo on porch_private.page_team (person_id) where joined_at is not null;
create index if not exists page_team_person on porch_private.page_team (person_id);
alter table porch_private.page_team enable row level security;
revoke all on porch_private.page_team from public, anon, authenticated;

-- {"id", "username", "name", "logo"} of the company, or null
alter table public.profile_looks add column if not exists company jsonb;

create or replace function porch_private.porch_page() returns uuid language sql stable security definer set search_path = '' as $$
  select id from public.profiles where username = 'porch' and is_page
$$;
create or replace function porch_private.may_have_team(p_page uuid) returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.profiles where id = p_page and is_page and verified in ('business', 'media', 'organization', 'government', 'official'))
$$;

/** Writes down which logo these people show now. */
create or replace function porch_private.show_company(p_people uuid[]) returns void language sql security definer set search_path = '' as $$
  insert into public.profile_looks as l (profile_id, company)
  select w.id, c.company from (select distinct unnest(p_people) as id) w
    join public.profiles x on x.id = w.id
    left join lateral (
      select jsonb_build_object('id', p.id, 'username', p.username, 'name', p.display_name, 'logo', p.avatar_url) as company
        from porch_private.page_team t join public.profiles p on p.id = t.page_id
       where t.person_id = w.id and t.joined_at is not null and porch_private.may_have_team(p.id)) c on true
   where c.company is not null or exists (select 1 from public.profile_looks o where o.profile_id = w.id and o.company is not null)
  on conflict (profile_id) do update set company = excluded.company
$$;
create or replace function porch_private.on_page_team() returns trigger language plpgsql security definer set search_path = '' as $$
begin
  perform porch_private.show_company(array[coalesce(new.person_id, old.person_id)]);
  return null;
end;
$$;
drop trigger if exists page_team_shows on porch_private.page_team;
create trigger page_team_shows after insert or update or delete on porch_private.page_team for each row execute function porch_private.on_page_team();

-- the page has another name or picture, or its tick is gone
create or replace function porch_private.on_company_changes() returns trigger language plpgsql security definer set search_path = '' as $$
begin
  perform porch_private.show_company(array(select person_id from porch_private.page_team where page_id = new.id and joined_at is not null));
  return null;
end;
$$;
drop trigger if exists company_changes on public.profiles;
create trigger company_changes after update of username, display_name, avatar_url, verified on public.profiles for each row
  when (new.is_page and (old.username, old.display_name, old.avatar_url, old.verified) is distinct from (new.username, new.display_name, new.avatar_url, new.verified))
  execute function porch_private.on_company_changes();
revoke all on function porch_private.porch_page(), porch_private.may_have_team(uuid), porch_private.show_company(uuid[]),
  porch_private.on_page_team(), porch_private.on_company_changes() from public, anon, authenticated;

-- a new notification: a company asks you to its team
do $$
declare d text;
begin
  select pg_get_constraintdef(oid) into d from pg_constraint where conname = 'notifications_kind_check' and conrelid = 'public.notifications'::regclass;
  if position('team_invite' in d) = 0 then
    if position('''notice''::text' in d) = 0 then raise exception 'migration 211: the kinds of notifications look different'; end if;
    alter table public.notifications drop constraint notifications_kind_check;
    execute 'alter table public.notifications add constraint notifications_kind_check ' || replace(d, '''notice''::text', '''notice''::text, ''team_invite''::text');
  end if;
end $$;

-- how often a company can invite in a day: only against spam, a team can be as big as it likes
do $$
declare d text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if position('teams.invites_per_day' in d) = 0 then
    if position('    (''bots.on''' in d) = 0 then raise exception 'migration 211: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', $r$    ('teams.invites_per_day',     'Groups',   'Team invitations a day',        'How many people a company''s page can invite to its team in a day. A team can be as big as it likes.', 500, 0, 10000),
    ('bots.on'$r$);
  end if;
end $$;

/** As a page: asks people to the team. Gives back how many were asked. */
create or replace function public.team_invite(p_people uuid[])
returns integer language plpgsql security definer set search_path = '' as $$
declare v_me uuid := public.me(); v_porch boolean; v_who uuid; v_n integer := 0; t porch_private.page_team;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if not porch_private.may_have_team(v_me) then raise exception 'team_needs_tick'; end if;
  v_porch := v_me = porch_private.porch_page();
  if v_porch and public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
  foreach v_who in array coalesce(p_people[1:100], '{}') loop
    if not exists (select 1 from public.profiles where id = v_who and not is_bot and not is_page) then continue; end if;
    if v_porch then
      if not exists (select 1 from public.staff_roles s join public.profile_owners o on o.owner_id = s.owner_id where o.profile_id = v_who) then raise exception 'badge_needs_role'; end if;
      if exists (select 1 from public.profile_owners a join public.profile_owners b on b.owner_id = a.owner_id and b.profile_id <> a.profile_id
                   join porch_private.page_team x on x.person_id = b.profile_id and x.page_id = v_me and x.declined_at is null where a.profile_id = v_who) then
        raise exception 'badge_on_another';
      end if;
    end if;
    select * into t from porch_private.page_team where page_id = v_me and person_id = v_who;
    if t.joined_at is not null or t.page_id is not null and t.declined_at is null then continue; end if;   -- already there, or waiting
    if (select count(*) from porch_private.page_team where page_id = v_me and invited_at > now() - interval '1 day') >= public.rule('teams.invites_per_day') then raise exception 'too_many_today'; end if;
    v_n := v_n + 1;
    -- blocked, or said no in the last 30 days: the page sees "waiting" and nobody is asked
    if t.declined_at > now() - interval '30 days' then
      update porch_private.page_team set hidden = false where page_id = v_me and person_id = v_who;
      continue;
    end if;
    insert into porch_private.page_team (page_id, person_id, declined_at) values (v_me, v_who, case when public.blocked_either(v_me, v_who) then now() end)
      on conflict (page_id, person_id) do update set invited_at = now(), declined_at = excluded.declined_at, hidden = false;
    delete from public.notifications where user_id = v_who and actor_id = v_me and kind = 'team_invite';
    perform public.notify(v_who, v_me, 'team_invite', null);
  end loop;
  return v_n;
end;
$$;

/** As a page: the team, and who hasn't answered. */
create or replace function public.page_team()
returns table (id uuid, username text, display_name text, avatar_url text, verified text, joined boolean) language sql stable security definer set search_path = '' as $$
  select p.id, p.username, p.display_name, p.avatar_url, p.verified::text, t.joined_at is not null
    from porch_private.page_team t join public.profiles p on p.id = t.person_id
   where t.page_id = public.me() and not t.hidden
   order by t.joined_at is not null, coalesce(t.joined_at, t.invited_at) desc limit 1000
$$;

/** As a page: takes somebody off the team, or the invitation back. */
create or replace function public.team_remove(p_person uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if v_me = porch_private.porch_page() and public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
  update porch_private.page_team set hidden = true where page_id = v_me and person_id = p_person and declined_at is not null;
  if not found then delete from porch_private.page_team where page_id = v_me and person_id = p_person; end if;
  delete from public.notifications where user_id = p_person and actor_id = v_me and kind = 'team_invite';
end;
$$;

/** As a person, looking at a page: 'invited', 'member' or null. */
create or replace function public.team_with(p_page uuid)
returns text language sql stable security definer set search_path = '' as $$
  select case when joined_at is not null then 'member' else 'invited' end from porch_private.page_team
   where page_id = p_page and person_id = public.me() and declined_at is null and porch_private.may_have_team(p_page)
$$;

/** As a person: yes (the logo shows; it takes the place of another company's), or no, which also leaves the team. */
create or replace function public.team_answer(p_page uuid, p_yes boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_yes then
    if not porch_private.may_have_team(p_page) or not exists (select 1 from porch_private.page_team where page_id = p_page and person_id = v_me and declined_at is null) then raise exception 'team_gone'; end if;
    delete from porch_private.page_team where person_id = v_me and page_id <> p_page and joined_at is not null;
    update porch_private.page_team set joined_at = coalesce(joined_at, now()), hidden = false where page_id = p_page and person_id = v_me;
  else
    delete from porch_private.page_team where page_id = p_page and person_id = v_me and joined_at is not null;   -- left: the page can ask again
    update porch_private.page_team set declined_at = now() where page_id = p_page and person_id = v_me and declined_at is null;
  end if;
  delete from public.notifications where user_id = v_me and actor_id = p_page and kind = 'team_invite';
end;
$$;
revoke all on function public.team_invite(uuid[]), public.page_team(), public.team_remove(uuid), public.team_with(uuid), public.team_answer(uuid, boolean) from public, anon;
grant execute on function public.team_invite(uuid[]), public.page_team(), public.team_remove(uuid), public.team_with(uuid), public.team_answer(uuid, boolean) to authenticated;

-- leaving the staff, in whatever way, takes Porch's logo away (the trigger on staff_roles is from 136)
create or replace function public.staff_badge_ends() returns trigger language plpgsql security definer set search_path = public as $$
begin
  delete from porch_private.page_team t using public.profile_owners o
   where o.owner_id = old.owner_id and t.person_id = o.profile_id and t.page_id = porch_private.porch_page();
  return null;
end;
$$;
revoke all on function public.staff_badge_ends() from public, anon, authenticated;

-- who has the "Porch Staff" tick now gets Porch's logo, and the tick they had before it (or the plain blue one).
-- Gold isn't given back: it is for Porch's own accounts, and the logo says now that they are on the team
insert into porch_private.page_team (page_id, person_id, joined_at)
select porch_private.porch_page(), p.id, now() from public.profiles p
 where p.verified = 'staff' and porch_private.may_have_team(porch_private.porch_page())
   and not exists (select 1 from porch_private.page_team t where t.person_id = p.id and t.joined_at is not null)
on conflict (page_id, person_id) do update set joined_at = now(), declined_at = null, hidden = false;
update public.profiles p set verified = coalesce((
    select case when a.details->>'from' in ('creator', 'figure', 'business', 'media', 'organization', 'government', 'identity') then a.details->>'from' end
      from public.audit_log a where a.action = 'verification.set' and a.target_profile = p.id and a.details->>'to' = 'staff' and a.details->>'from' is distinct from 'staff'
     order by a.created_at desc limit 1), 'person')
 where p.verified = 'staff';
insert into public.verification_checks (profile_id, name)
select t.person_id, p.display_name from porch_private.page_team t join public.profiles p on p.id = t.person_id
 where t.page_id = porch_private.porch_page() and p.verified is not null on conflict (profile_id) do nothing;

-- the picture a company had when it was checked: with another one it is looked at again, because it stands beside people's names
alter table public.verification_checks add column if not exists picture text;
update public.verification_checks c set picture = p.avatar_url from public.profiles p where p.id = c.profile_id and p.is_page and c.picture is null;
create or replace function public.mark_verified_checked(p_profile uuid)
returns void language sql security definer set search_path = public as $$
  insert into public.verification_checks (profile_id, name, picture, checked_by)
  select id, display_name, case when is_page then avatar_url end, auth.uid() from public.profiles where id = p_profile
  on conflict (profile_id) do update set name = excluded.name, picture = excluded.picture, checked_by = excluded.checked_by, checked_at = now();
$$;
revoke all on function public.mark_verified_checked(uuid) from public, anon, authenticated;

do $$
declare
  f record; d text; n text;
begin
  for f in select * from (values
    ('public.verified_list()', 'case when c.name = p.display_name then c.checked_at end',
      'case when c.name = p.display_name and (c.picture is not distinct from p.avatar_url or not exists (select 1 from porch_private.page_team pt where pt.page_id = p.id and pt.joined_at is not null)) then c.checked_at end'),
    -- the plain blue tick can be asked for and given again
    ('public.request_verification(text,text,text,text[])', $a$if p_kind = 'person' then raise exception 'use_id_badge'; end if;$a$,
      $b$if p_kind = 'person' and (select is_page from public.profiles where id = v_me) then raise exception 'badge_people_only'; end if;$b$),
    ('public.request_verification(text,text,text,text[])', $a$p_kind not in ('creator', 'figure',$a$, $b$p_kind not in ('person', 'creator', 'figure',$b$),
    ('public.review_verification(bigint,boolean,text)', $a$case r.kind when 'person' then 'creator' else r.kind end$a$, 'r.kind'),
    ('public.set_verified(uuid,text)', $a$if p_kind = 'person' and v_old is distinct from 'person' then raise exception 'bad_kind'; end if;$a$,
      $b$if p_kind = 'person' and exists (select 1 from public.profiles where id = p_profile and (is_bot or is_page)) then raise exception 'badge_people_only'; end if;$b$),
    -- the staff tick is given no more
    ('public.set_verified(uuid,text)', $a$'official', 'identity', 'staff') then raise exception 'bad_kind'$a$, $b$'official', 'identity') then raise exception 'bad_kind'$b$),
    ('public.recheck_verified(uuid,boolean,text)', 'There are ticks for creators, public figures, businesses, news, organizations and government.',
      'There are ticks for creators, public figures, businesses, news, organizations, government, and for anyone known for their work.')
  ) v(fn, was, now_) loop
    d := replace(pg_get_functiondef(f.fn::regprocedure), chr(13), '');
    if position(f.now_ in d) > 0 and (f.now_ <> 'r.kind' or position(f.was in d) = 0) then continue; end if;
    if position(f.was in d) = 0 then raise exception 'migration 211: % looks different', f.fn; end if;
    execute replace(d, f.was, f.now_);
  end loop;
end $$;
commit;
notify pgrst, 'reload schema';
