-- 084: a deeper About section, with privacy per item (like Facebook).
--  - New items: pronouns, languages, social links (up to 6), and whether to show your birth year.
--  - Each item can have its own audience (everyone / friends / only me); items without one use the
--    section's audience as before.
--  - Other people read About through profile_about(), which leaves out every item they may not
--    see (the birth year too, unless shown). Migration 085 then stops direct reads of the table;
--    it waits until the apps that use profile_about are out.
--  - Birthday reminders follow the birthday's own audience.
-- Safe to run more than once.

alter table public.profile_details add column if not exists pronouns text not null default '';
alter table public.profile_details add column if not exists languages text[] not null default '{}';
alter table public.profile_details add column if not exists links text[] not null default '{}';
alter table public.profile_details add column if not exists show_birth_year boolean not null default false;
alter table public.profile_details add column if not exists field_visibility jsonb not null default '{}'::jsonb;

alter table public.profile_details drop constraint if exists profile_details_pronouns_len;
alter table public.profile_details add constraint profile_details_pronouns_len check (char_length(pronouns) <= 24);
alter table public.profile_details drop constraint if exists profile_details_languages_len;
alter table public.profile_details add constraint profile_details_languages_len
  check (cardinality(languages) <= 10 and char_length(array_to_string(languages, '|')) <= 300);
alter table public.profile_details drop constraint if exists profile_details_links_ok;
alter table public.profile_details add constraint profile_details_links_ok
  check (cardinality(links) <= 6 and array_to_string(links, ' ') !~ '[[:space:]]{2}'
         and char_length(array_to_string(links, '|')) <= 1300);
alter table public.profile_details drop constraint if exists profile_details_field_visibility_ok;
alter table public.profile_details add constraint profile_details_field_visibility_ok
  check (jsonb_typeof(field_visibility) = 'object');

-- Tidies what people type: trims, drops empties and repeats, keeps only proper web links and
-- only known items with known audiences.
create or replace function public.profile_details_clean()
returns trigger language plpgsql set search_path = public as $$
declare
  keys constant text[] := array['relationship','places','work','education','birthday','hobbies',
                                'languages','pronouns','website','links'];
  k text; v text; clean jsonb := '{}'::jsonb;
begin
  new.pronouns := btrim(coalesce(new.pronouns, ''));
  new.languages := coalesce((select array_agg(x order by o) from (
      select distinct on (lower(btrim(l))) btrim(l) x, o from unnest(new.languages) with ordinality u(l, o)
       where btrim(l) <> '' order by lower(btrim(l)), o) s), '{}');
  new.links := coalesce((select array_agg(x order by o) from (
      select distinct on (btrim(l)) btrim(l) x, o from unnest(new.links) with ordinality u(l, o)
       where btrim(l) ~* '^https?://[^[:space:]/]+\.[^[:space:]]+$' and char_length(btrim(l)) <= 200
       order by btrim(l), o) s), '{}');
  for k, v in select key, value from jsonb_each_text(coalesce(new.field_visibility, '{}'::jsonb)) loop
    if k = any(keys) and v in ('everyone', 'friends', 'only_me') then clean := clean || jsonb_build_object(k, v); end if;
  end loop;
  new.field_visibility := clean;
  return new;
end;
$$;
revoke execute on function public.profile_details_clean() from public, anon, authenticated;
drop trigger if exists profile_details_clean on public.profile_details;
create trigger profile_details_clean before insert or update on public.profile_details
  for each row execute function public.profile_details_clean();

grant insert (pronouns, languages, links, show_birth_year, field_visibility) on public.profile_details to authenticated;
grant update (pronouns, languages, links, show_birth_year, field_visibility) on public.profile_details to authenticated;

-- May the viewer see an item with this audience? (The person's own rules for blocks and private
-- profiles are checked once in profile_about.)
create or replace function public.about_allows(p_level text, p_friends boolean)
returns boolean language sql immutable set search_path = public as $$
  select case p_level when 'everyone' then true when 'friends' then p_friends else false end;
$$;
revoke execute on function public.about_allows(text, boolean) from public, anon;
grant execute on function public.about_allows(text, boolean) to authenticated;

-- Someone's About, with only the items you may see. The birth year is left out (shown as 1904,
-- a leap year, with birth_year_hidden) unless they chose to show it.
drop function if exists public.profile_about(uuid);
create function public.profile_about(p_profile uuid)
returns table(profile_id uuid, visibility text, current_city text, hometown text, places text[], work text,
              education text, hobbies text[], website text, birthday date, birth_year_hidden boolean,
              relationship_status text, partner uuid, pronouns text, languages text[], links text[],
              show_birth_year boolean, field_visibility jsonb)
language sql stable security definer set search_path = public as $$
  with v as materialized (
    select public.me() as me, public.owns(p_profile) or public.is_admin() as full
  ), d as (
    select pd.*, v.full,
           v.full or (not public.blocked_either(v.me, pd.profile_id) and public.can_see_private(v.me, pd.profile_id)) as reach,
           public.are_friends(v.me, pd.profile_id) as friends
      from public.profile_details pd cross join v
     where pd.profile_id = p_profile
  ), s as (
    select d.*, (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'relationship', d.visibility), d.friends))) as see_rel,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'places', d.visibility), d.friends))) as see_places,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'work', d.visibility), d.friends))) as see_work,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'education', d.visibility), d.friends))) as see_edu,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'birthday', d.visibility), d.friends))) as see_bday,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'hobbies', d.visibility), d.friends))) as see_hobbies,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'languages', d.visibility), d.friends))) as see_lang,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'pronouns', d.visibility), d.friends))) as see_pron,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'website', d.visibility), d.friends))) as see_site,
           (d.full or (d.reach and public.about_allows(coalesce(d.field_visibility->>'links', d.visibility), d.friends))) as see_links
      from d
  )
  select s.profile_id, case when s.full then s.visibility end,
         case when s.see_places then s.current_city else '' end,
         case when s.see_places then s.hometown else '' end,
         case when s.see_places then s.places else '{}'::text[] end,
         case when s.see_work then s.work else '' end,
         case when s.see_edu then s.education else '' end,
         case when s.see_hobbies then s.hobbies else '{}'::text[] end,
         case when s.see_site then s.website else '' end,
         case when not s.see_bday or s.birthday is null then null
              when s.full or s.show_birth_year then s.birthday
              else make_date(1904, extract(month from s.birthday)::int, extract(day from s.birthday)::int) end,
         s.see_bday and s.birthday is not null and not (s.full or s.show_birth_year),
         case when s.see_rel then s.relationship_status end,
         case when s.see_rel then s.partner end,
         case when s.see_pron then s.pronouns else '' end,
         case when s.see_lang then s.languages else '{}'::text[] end,
         case when s.see_links then s.links else '{}'::text[] end,
         case when s.full then s.show_birth_year else false end,
         case when s.full then s.field_visibility else '{}'::jsonb end
    from s
   where s.full or s.reach;
$$;
revoke execute on function public.profile_about(uuid) from public, anon;
grant execute on function public.profile_about(uuid) to authenticated;

-- Birthday reminders follow the birthday's own audience.
create or replace function public.friend_birthdays(p_days integer default 7)
returns table(profile_id uuid, username text, display_name text, avatar_url text, next_birthday date, days_away integer)
language sql stable security definer set search_path = public as $$
  with today as (select (now() at time zone 'Asia/Dhaka')::date as d),
  m as materialized (select public.me() as id),
  friends as (
    select case when f.requester = m.id then f.addressee else f.requester end as id
      from public.friendships f cross join m
     where f.status = 'accepted' and m.id in (f.requester, f.addressee)
  ),
  b as (
    select p.id, p.username, p.display_name, p.avatar_url,
           case when public.birthday_in(pd.birthday, extract(year from t.d)::int) >= t.d
                then public.birthday_in(pd.birthday, extract(year from t.d)::int)
                else public.birthday_in(pd.birthday, extract(year from t.d)::int + 1) end as next_day,
           t.d as today
      from friends fr
      join public.profile_details pd on pd.profile_id = fr.id
       and pd.birthday is not null
       and coalesce(pd.field_visibility->>'birthday', pd.visibility) in ('everyone', 'friends')
      join public.profiles p on p.id = fr.id
      cross join m
      cross join today t
     where not public.blocked_either(m.id, fr.id)
  )
  select id, username, display_name, avatar_url, next_day, (next_day - today)::int
    from b
   where next_day - today <= least(greatest(coalesce(p_days, 7), 0), 366)
   order by next_day, display_name
   limit 500;
$$;
revoke execute on function public.friend_birthdays(integer) from public, anon;
grant execute on function public.friend_birthdays(integer) to authenticated;
