-- Update 135: "View as" on your own profile. See it the way other people do: someone who isn't connected
-- to you, a friend, or one friend you pick. (Not the owner's "See as them": this shows only your OWN profile.)
--
-- Everything here is about the profile in use (me()) and only reads. The answers are true or false, or your own
-- things; nothing about the other person comes out:
--   * one friend must really be your friend, so it can't tell you who blocked you or who is on the site;
--   * other people's posts on your profile (reposts, posts you're tagged in) show only when anyone may see
--     them, so it never tells what a friend can or can't see of somebody else.
-- Safe to run again.

-- May "they" see this post on my profile? For p_person null: anyone (p_friend false) or a plain friend.
create or replace function public.preview_sees_post(p_me uuid, p_friend boolean, p_person uuid, p_post bigint)
returns boolean language sql stable security definer set search_path to 'public' as $$
  select case
      when po.author_id <> p_me then po.audience = 'public' and not a.is_private
            and (po.community_id is null or (select c.privacy from public.communities c where c.id = po.community_id) = 'public')
      when p_person is not null then public.can_see_post_as(p_person, po.id)
      when p_friend then po.audience in ('public', 'friends', 'fof')
      else po.audience = 'public' and not a.is_private end
    from public.posts po join public.profiles a on a.id = po.author_id
   where po.id = p_post;
$$;
revoke all on function public.preview_sees_post(uuid, boolean, uuid, bigint) from public, anon, authenticated;

-- 'public', 'friend' or 'person' (with p_person): fails for anything else.
create or replace function public.preview_check(p_as text, p_person uuid)
returns uuid language plpgsql stable security definer set search_path to 'public' as $$
declare m uuid := public.me();
begin
  if m is null or p_as is null or p_as not in ('public', 'friend', 'person')
     or (p_as = 'person') <> (p_person is not null)
     or (p_as = 'person' and not public.are_friends(m, p_person)) then
    raise exception 'not_allowed' using errcode = 'P0001';
  end if;
  return m;
end;
$$;
revoke all on function public.preview_check(text, uuid) from public, anon, authenticated;

-- The profile itself: what is open, About and highlights. The same rules as can_see_private, profile_about,
-- can_see_highlight_story, can_see_list, can_see_status and can_reach (the test compares them).
create or replace function public.profile_preview(p_as text, p_person uuid default null)
returns jsonb language plpgsql stable security definer set search_path to 'public' as $$
declare
  m uuid := public.preview_check(p_as, p_person);
  fr boolean := p_as <> 'public';
  p public.profiles;
  d public.profile_details;
  reach boolean;
  about jsonb;
begin
  select * into p from public.profiles where id = m;
  reach := fr or not coalesce(p.is_private, false);
  select * into d from public.profile_details where profile_id = m;
  if reach and d.profile_id is not null then
    -- take out each part this person may not see
    about := to_jsonb(d) - array['visibility', 'field_visibility', 'show_birth_year', 'updated_at']
      || jsonb_build_object('visibility', null, 'show_birth_year', false, 'field_visibility', '{}'::jsonb,
           'birth_year_hidden', d.birthday is not null and not d.show_birth_year,
           'birthday', case when d.birthday is null then null when d.show_birth_year then d.birthday
                            else make_date(1904, extract(month from d.birthday)::int, extract(day from d.birthday)::int) end);
    select about || coalesce(jsonb_object_agg(x.col, x.nothing), '{}'::jsonb) into about
      from (values ('relationship', 'relationship_status', 'null'::jsonb), ('relationship', 'partner', 'null'),
                   ('places', 'current_city', '""'), ('places', 'hometown', '""'), ('places', 'places', '[]'),
                   ('work', 'work', '""'), ('education', 'education', '""'), ('birthday', 'birthday', 'null'),
                   ('birthday', 'birth_year_hidden', 'false'), ('hobbies', 'hobbies', '[]'), ('languages', 'languages', '[]'),
                   ('pronouns', 'pronouns', '""'), ('website', 'website', '""'), ('links', 'links', '[]')) x(part, col, nothing)
     where not public.about_allows(coalesce(d.field_visibility->>x.part, d.visibility), fr);
  end if;
  return jsonb_build_object(
    'can_see', reach,
    'about', about,
    'friends_list', reach and case p.friends_list_visibility when 'everyone' then true when 'friends' then fr else false end,
    'follows_list', reach and case p.follows_list_visibility when 'everyone' then true when 'friends' then fr else false end,
    'status', fr and p.status_visibility in ('everyone', 'friends'),
    'message', not p.is_page and case p.message_privacy when 'everyone' then true when 'friends' then fr else false end,
    'highlights', coalesce((
      select jsonb_agg(jsonb_build_object('id', h.id, 'title', h.title, 'cover_image', c.image_url,
               'cover_text', left(c.text_body, 40), 'cover_bg', c.bg, 'story_count', c.n) order by h.created_at desc)
        from public.story_highlights h
        cross join lateral (
          select s.image_url, s.text_body, s.bg, count(*) over () as n
            from public.story_highlight_items i join public.stories s on s.id = i.story_id
           where i.highlight_id = h.id and s.profile_id = m
             and case when p_person is not null then public.can_see_highlight_story(p_person, s)
                      else reach and (s.audience = 'everyone' or (fr and s.audience not in ('close_friends', 'everyone'))) end
           order by s.created_at desc limit 1) c
       where h.profile_id = m), '[]'::jsonb));
end;
$$;

-- The posts, newest first, 20 at a time: {"pinned": post or null, "posts": [...], "reposts": [...]}. The pinned one and
-- the reposts come with the first page only. "quote_hidden": the quoted post is not for them.
create or replace function public.profile_preview_posts(p_as text, p_person uuid default null, p_before timestamptz default null)
returns jsonb language plpgsql stable security definer set search_path to 'public' as $$
declare
  m uuid := public.preview_check(p_as, p_person);
  fr boolean := p_as <> 'public';
  pin bigint;
  ids bigint[];
  list jsonb;
  re jsonb := '[]'::jsonb;
begin
  if not fr and (select is_private from public.profiles where id = m) then
    return jsonb_build_object('pinned', null, 'posts', '[]'::jsonb, 'reposts', re);
  end if;
  select pp.post_id into pin from public.profile_pins pp join public.posts po on po.id = pp.post_id
   where pp.profile_id = m and po.author_id = m and not po.hidden_from_profile and po.community_id is null
     and public.preview_sees_post(m, fr, p_person, po.id);
  select array_agg(x.id order by x.created_at desc, x.id desc) into ids from (
    select po.id, po.created_at from public.posts po
     where po.community_id is null and (p_before is null or po.created_at < p_before)
       and po.id is distinct from pin
       and ((po.author_id = m and not po.hidden_from_profile)
            or po.id in (select t.post_id from public.post_tags t where t.profile_id = m and t.status = 'accepted'))
       and public.preview_sees_post(m, fr, p_person, po.id)
     order by po.created_at desc, po.id desc limit 20) x;
  select coalesce(jsonb_agg(f.post || jsonb_build_object('quote_hidden',
           coalesce((f.post->>'quote_of') is not null and not coalesce(
             public.preview_sees_post(m, fr, p_person, (f.post->>'quote_of')::bigint), false), false)) order by u.n), '[]'::jsonb)
    into list
    from unnest(case when p_before is null and pin is not null then pin || coalesce(ids, '{}') else ids end) with ordinality u(id, n)
    cross join lateral (select public.feed_posts_with_photos(p_limit := 1, p_post := u.id) -> 0 as post offset 0) f
   where f.post is not null;
  if p_before is null then
    select coalesce(jsonb_agg(r || jsonb_build_object('quote_hidden', coalesce((r->>'quote_of') is not null
             and not coalesce(public.preview_sees_post(m, fr, null, (r->>'quote_of')::bigint), false), false))), '[]'::jsonb) into re
      from jsonb_array_elements(public.profile_reposts(m, 20)) r
     where public.preview_sees_post(m, fr, null, (r->>'id')::bigint);
  end if;
  return jsonb_build_object(
    'pinned', case when p_before is null and pin is not null then list->0 end,
    'posts', case when p_before is null and pin is not null then list - 0 else list end,
    'reposts', re);
end;
$$;

revoke all on function public.profile_preview(text, uuid) from public, anon;
revoke all on function public.profile_preview_posts(text, uuid, timestamptz) from public, anon;
grant execute on function public.profile_preview(text, uuid) to authenticated;
grant execute on function public.profile_preview_posts(text, uuid, timestamptz) to authenticated;
notify pgrst, 'reload schema';
