-- 205: a bot can look at somebody's profile (the owner's wish, 2 Jan 2027, for Lily: "who is Shuvo with?").
-- Only bots that may read the feed, and only what the person set to everyone: the same as anybody on Porch sees.
-- Never: a private profile's details, birthday, gender, friends, status, time last seen, test results.
-- Nobody finds who blocked the bot or one of its maker's profiles: a bot is no way around a block.
-- Ten a minute and 200 a day, so nobody copies everybody's profiles with it. Safe to run more than once.
begin;

create or replace function public.bot_people(p_key text, p_who text) returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_maker uuid; w text := lower(trim(ltrim(trim(left(coalesce(p_who, ''), 60)), '@'))); v_like text;
begin
  perform porch_private.bot_slow(v_bot, 'profiles', 10);
  select owner_id into v_maker from public.bots where profile_id = v_bot and can_read = 'yes';
  if v_maker is null then raise exception 'reading needs approval'; end if;
  if (select n from porch_private.bot_days where bot = v_bot and what = 'profiles' and day = (now() at time zone 'Asia/Dhaka')::date) > 200 then
    raise exception 'enough for today: at most 200 profiles a day';
  end if;
  if length(w) < 2 then raise exception 'say a name or username'; end if;
  v_like := replace(replace(replace(w, '\', '\\'), '%', '\%'), '_', '\_');
  return (
    with hit as (
      select p.*, (p.username = w) as exact, (lower(p.display_name) = w) as same,
             exists (select 1 from public.chat_members a join public.chat_members b on b.chat_id = a.chat_id where a.profile_id = v_bot and b.profile_id = p.id) as near,
             (select count(*) from public.follows f where f.followee = p.id and f.status = 'accepted') as followers
        from public.profiles p
       where (p.username = w or p.username like v_like || '%' or p.display_name ilike v_like || '%' or p.display_name ilike '% ' || v_like || '%')
         and not public.owner_banned(p.id)
         and not exists (select 1 from (select v_bot as x union select o.profile_id from public.profile_owners o where o.owner_id = v_maker) m where public.blocked_either(m.x, p.id))
    ), best as (select * from hit where exact or not exists (select 1 from hit where exact) order by exact desc, near desc, same desc, followers desc, id limit 5)
    select coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('id', b.id, 'name', b.display_name, 'username', b.username, 'is_bot', b.is_bot, 'is_page', b.is_page,
        'private', case when b.is_private then true end))
      || case when b.is_private then '{}'::jsonb else jsonb_strip_nulls(jsonb_build_object('bio', nullif(b.bio, ''), 'followers', b.followers, 'about', (
          select nullif(coalesce(jsonb_object_agg(x.col, x.val) filter (where x.val not in ('""'::jsonb, '[]'::jsonb, 'null'::jsonb)), '{}'), '{}'::jsonb)
            from public.profile_details d
            cross join lateral (values ('places', 'lives_in', to_jsonb(d.current_city)), ('places', 'from', to_jsonb(d.hometown)), ('work', 'work', to_jsonb(d.work)), ('education', 'education', to_jsonb(d.education)),
              ('relationship', 'relationship', to_jsonb(d.relationship_status)),
              ('relationship', 'partner', (select to_jsonb(q.display_name || ' (@' || q.username || ')') from public.profiles q where q.id = d.partner and not public.owner_banned(q.id)
                 and not exists (select 1 from (select v_bot as x union select o.profile_id from public.profile_owners o where o.owner_id = v_maker) m where public.blocked_either(m.x, q.id)))),
              ('hobbies', 'hobbies', to_jsonb(d.hobbies)), ('languages', 'languages', to_jsonb(d.languages)), ('pronouns', 'pronouns', to_jsonb(d.pronouns)), ('website', 'website', to_jsonb(d.website)), ('links', 'links', to_jsonb(d.links))) x(part, col, val)
           where d.profile_id = b.id and public.about_allows(coalesce(d.field_visibility ->> x.part, d.visibility), false)))) end
      order by b.exact desc, b.near desc, b.same desc, b.followers desc, b.id), '[]'::jsonb) from best b);
end $$;
revoke execute on function public.bot_people(text, text) from public;
grant execute on function public.bot_people(text, text) to anon, authenticated;

notify pgrst, 'reload schema';
commit;
