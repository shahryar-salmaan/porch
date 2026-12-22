-- 057: birthday reminders ("Today is Rafi's birthday").
-- Only your friends' birthdays, and only those they share with friends or everyone
-- (Profile > About > who can see). The year is never returned, so ages stay private.
-- Days are counted in Bangladesh time. Safe to run more than once.

-- A birthday in a given year (29 February becomes 28 February outside leap years).
create or replace function public.birthday_in(p_birthday date, p_year int)
returns date language sql immutable set search_path = public as $$
  select make_date(p_year, extract(month from p_birthday)::int,
                   least(extract(day from p_birthday)::int,
                         extract(day from (make_date(p_year, extract(month from p_birthday)::int, 1) + interval '1 month - 1 day'))::int));
$$;
revoke execute on function public.birthday_in(date, int) from public, anon;
grant execute on function public.birthday_in(date, int) to authenticated;

-- Friends with a birthday today or in the next p_days days (at most 31), soonest first.
create or replace function public.friend_birthdays(p_days int default 7)
returns table (profile_id uuid, username text, display_name text, avatar_url text, next_birthday date, days_away int)
language sql stable security invoker set search_path = public as $$
  with today as (select (now() at time zone 'Asia/Dhaka')::date as d),
  friends as (
    select case when f.requester = public.me() then f.addressee else f.requester end as id
      from public.friendships f
     where f.status = 'accepted' and public.me() in (f.requester, f.addressee)
  ),
  b as (
    select p.id, p.username, p.display_name, p.avatar_url,
           case when public.birthday_in(pd.birthday, extract(year from t.d)::int) >= t.d
                then public.birthday_in(pd.birthday, extract(year from t.d)::int)
                else public.birthday_in(pd.birthday, extract(year from t.d)::int + 1) end as next_day,
           t.d as today
      from friends fr
      join public.profile_details pd on pd.profile_id = fr.id
       and pd.birthday is not null and pd.visibility in ('everyone', 'friends')
      join public.profiles p on p.id = fr.id
      cross join today t
  )
  select id, username, display_name, avatar_url, next_day, (next_day - today)::int
    from b
   where next_day - today <= least(greatest(coalesce(p_days, 7), 0), 31)
   order by next_day, display_name
   limit 50;
$$;
revoke execute on function public.friend_birthdays(int) from public, anon;
grant execute on function public.friend_birthdays(int) to authenticated;
