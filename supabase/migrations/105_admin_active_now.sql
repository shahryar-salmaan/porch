-- 105: who is using Porch right now, and the most active people. Safe to re-run.
--  * admin_active: how many people are here. Staff with stats.view; totals only.
--  * owner_active_people / owner_most_active: names, for the owner only.
--    Includes people who hide their status from others ("hidden" says so). The owner's decision; the privacy page
--    and the setting itself say it. Never widen the names to other staff.
--  * app_time: seconds a day each profile has Porch open. Counted from the moment this runs, kept 90 days.
create index if not exists presence_updated_idx on public.presence (updated_at desc);

create table if not exists public.app_time (
  profile_id  uuid not null references public.profiles (id) on delete cascade,
  day         date not null,
  seconds     int not null default 0,
  primary key (profile_id, day)
);
create index if not exists app_time_day_idx on public.app_time (day);
alter table public.app_time enable row level security;
drop policy if exists "people read their own time" on public.app_time;
create policy "people read their own time" on public.app_time for select to authenticated using (public.owns(profile_id));
revoke all on public.app_time from anon, authenticated;
grant select on public.app_time to authenticated;   -- written only by the trigger below

-- An open app says "I'm here" every 25 seconds. The time since the last one is added, unless the app was away in between.
-- Two phones at once don't count double: both refresh the same row.
create or replace function public.add_app_time()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare v_s int := round(extract(epoch from new.updated_at - old.updated_at));
begin
  if v_s between 1 and 75 then
    insert into public.app_time as a (profile_id, day, seconds)
    values (new.user_id, (now() at time zone 'Asia/Dhaka')::date, v_s)
    on conflict (profile_id, day) do update set seconds = least(a.seconds + excluded.seconds, 86400);
  end if;
  return null;
end;
$$;
revoke all on function public.add_app_time() from public, anon, authenticated;
drop trigger if exists add_app_time on public.presence;
create trigger add_app_time after update on public.presence for each row execute function public.add_app_time();

do $$
begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-old-app-time', '20 21 * * *', 'delete from public.app_time where day < current_date - 90');
  end if;
end;
$$;

-- Someone with several profiles counts once; bots and pages don't count.
create or replace function public.admin_active()
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
begin
  if not public.has_perm('stats.view') then raise exception 'not_allowed'; end if;
  return (
    select json_build_object(
      'now',  count(distinct po.owner_id) filter (where pr.updated_at > now() - interval '75 seconds'),
      'hour', count(distinct po.owner_id) filter (where pr.updated_at > now() - interval '1 hour'),
      'day',  count(distinct po.owner_id))
      from public.presence pr
      join public.profiles p on p.id = pr.user_id and not p.is_bot and not p.is_page
      join public.profile_owners po on po.profile_id = pr.user_id
     where pr.updated_at > now() - interval '24 hours');
end;
$$;

-- Everyone here in the last hour, newest first ("now": Porch is open this minute).
create or replace function public.owner_active_people()
returns table (id uuid, username text, display_name text, avatar_url text, verified text, here boolean, seen_at timestamptz, today int, hidden boolean)
language plpgsql stable security definer set search_path = public, pg_temp as $$
#variable_conflict use_column
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, p.verified::text,
           pr.updated_at > now() - interval '75 seconds', pr.updated_at, coalesce(a.seconds, 0),
           pr.state = 'invisible' or p.status = 'invisible' or p.status_visibility not in ('everyone', 'friends')
      from public.presence pr
      join public.profiles p on p.id = pr.user_id and not p.is_bot and not p.is_page
      left join public.app_time a on a.profile_id = p.id and a.day = (now() at time zone 'Asia/Dhaka')::date
     where pr.updated_at > now() - interval '1 hour'
     order by pr.updated_at > now() - interval '75 seconds' desc, coalesce(a.seconds, 0) desc, pr.updated_at desc limit 100;
end;
$$;

-- Time in Porch: everyone together for each of the last 14 days, and the 20 people with the most in the last p_days.
create or replace function public.owner_most_active(p_days int default 7)
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v_today date := (now() at time zone 'Asia/Dhaka')::date;
  v_from date := v_today + 1 - least(greatest(coalesce(p_days, 7), 1), 30);
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return json_build_object(
    'days', (select json_agg(json_build_object('day', d::date, 'minutes', (select coalesce(sum(a.seconds), 0) / 60 from public.app_time a where a.day = d::date)) order by d)
               from generate_series(v_today - 13, v_today, interval '1 day') d),
    'people', coalesce((select json_agg(x order by x.seconds desc, x.username) from (
       select p.id, p.username, p.display_name, p.avatar_url, p.verified::text as verified, sum(a.seconds)::int as seconds, count(*)::int as days
         from public.app_time a
         join public.profiles p on p.id = a.profile_id and not p.is_bot and not p.is_page
        where a.day >= v_from
        group by p.id order by sum(a.seconds) desc, p.username limit 20) x), '[]'::json));
end;
$$;
revoke all on function public.admin_active(), public.owner_active_people(), public.owner_most_active(int) from public, anon;
grant execute on function public.admin_active(), public.owner_active_people(), public.owner_most_active(int) to authenticated;
