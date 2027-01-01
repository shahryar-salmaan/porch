-- Porch 159: a mention or link with someone's old username still leads to them. Safe to run more than once.
-- The old username stays theirs in this way until somebody else takes it (rule names.username_hold_days says from when they can).
begin;

create table if not exists porch_private.old_usernames (
  username   text primary key,
  profile_id uuid not null references public.profiles (id) on delete cascade,
  since      timestamptz not null default now()
);
create index if not exists old_usernames_profile_idx on porch_private.old_usernames (profile_id);
alter table porch_private.old_usernames enable row level security;
revoke all on porch_private.old_usernames from public, anon, authenticated;

/** Whoever changes it (the person, staff, the owner): remember the old one, and let go of the new one. */
create or replace function porch_private.keep_old_username()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  delete from porch_private.old_usernames where username = new.username;
  if tg_op = 'UPDATE' and new.username <> old.username then
    insert into porch_private.old_usernames (username, profile_id) values (old.username, new.id)
    on conflict (username) do update set profile_id = excluded.profile_id, since = now();
  end if;
  return null;
end;
$$;
drop trigger if exists keep_old_username on public.profiles;
create trigger keep_old_username after insert or update of username on public.profiles
  for each row execute function porch_private.keep_old_username();

-- changes from before today: the ones written down since 155, and the username somebody signed up with
insert into porch_private.old_usernames (username, profile_id, since)
select distinct on (x.username) x.username, x.profile_id, x.since from (
  select c.old_username as username, c.profile_id, c.changed_at as since from porch_private.name_changes c where c.old_username is not null
  union all
  select lower(trim(u.raw_user_meta_data ->> 'username')), o.profile_id, u.created_at
    from auth.users u join public.profile_owners o on o.owner_id = u.id and o.is_main) x
 where public.valid_username(x.username) and not exists (select 1 from public.profiles p where p.username = x.username)
 order by x.username, x.since desc
on conflict (username) do nothing;

/** Who these usernames belong to, or belonged to last: for mentions and links. Someone who blocked you isn't told. */
create or replace function public.people_by_username(p_names text[])
returns table (asked text, username text, display_name text)
language sql stable security definer set search_path = '' as $$
  select a.name, p.username, p.display_name
    from (select distinct lower(n) as name from unnest(p_names[1:60]) n) a
    join lateral (
      select q.* from public.profiles q where q.username = a.name
      union all
      select q.* from porch_private.old_usernames o join public.profiles q on q.id = o.profile_id
       where o.username = a.name and not exists (select 1 from public.profiles z where z.username = a.name)
      limit 1) p on true
   where auth.uid() is not null and (public.owns(p.id) or not public.has_blocked(p.id, public.me()));
$$;
revoke all on function public.people_by_username(text[]) from public, anon;
grant execute on function public.people_by_username(text[]) to authenticated;
revoke all on function porch_private.keep_old_username() from public, anon, authenticated;
notify pgrst, 'reload schema';

commit;
