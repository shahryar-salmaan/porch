-- 099: a profile's reposts in one request. Safe to run more than once.
--
-- Profiles used to ask for the list of reposts and then for every post on its own: up to 21 requests
-- each time someone opened a profile. It runs with the reader's own rights, so the privacy rules of
-- reposts apply, and each post still comes from the feed function, which leaves out what you may not see.
create or replace function public.profile_reposts(p_profile uuid, p_limit int default 20)
returns jsonb language sql stable security invoker set search_path = public as $$
  with page as (
    select r.post_id, r.created_at from public.reposts r
     where r.profile_id = p_profile
     order by r.created_at desc
     limit least(greatest(coalesce(p_limit, 20), 1), 50)
  ),
  shown as materialized (select created_at, public.feed_posts_with_photos(p_limit := 1, p_post := post_id) -> 0 as post from page)
  select coalesce(jsonb_agg(s.post || jsonb_build_object('reposted_at', s.created_at,
           'reposter', jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name)) order by s.created_at desc), '[]'::jsonb)
    from shown s join public.profiles p on p.id = p_profile
   where s.post is not null;
$$;
revoke all on function public.profile_reposts(uuid, int) from public, anon;
grant execute on function public.profile_reposts(uuid, int) to authenticated;
