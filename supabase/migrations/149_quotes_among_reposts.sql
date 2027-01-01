-- 149: quotes stand in the Reposts tab too. Safe to run more than once.
--
-- Someone who shares a post with their own words looks for it under Reposts, and it was only under Posts.
-- Now that tab has both, newest first. A quote comes without "reposter": the apps then show it as the
-- person's own post, with no "reposted" line above it. Apps already installed show it the same way.
-- Runs with the reader's own rights, as before.
create or replace function public.profile_reposts(p_profile uuid, p_limit int default 20)
returns jsonb language sql stable security invoker set search_path = public as $$
  with n as (select least(greatest(coalesce(p_limit, 20), 1), 50) as most),
  page as (
    select * from (
      (select r.post_id, r.created_at, false as quote from public.reposts r
        where r.profile_id = p_profile
        order by r.created_at desc limit (select most from n))
      union all
      (select q.id, q.created_at, true from public.posts q
        where q.author_id = p_profile and q.quote_of is not null and q.community_id is null and not q.hidden_from_profile
          -- their own quote, reposted by themselves: once is enough
          and not exists (select 1 from public.reposts r where r.post_id = q.id and r.profile_id = p_profile)
        order by q.created_at desc limit (select most from n))
    ) both_kinds
    order by created_at desc, post_id desc limit (select most from n)
  ),
  shown as materialized (
    select post_id, created_at, quote, public.feed_posts_with_photos(p_limit := 1, p_post := post_id) -> 0 as post from page)
  select coalesce(jsonb_agg(s.post || jsonb_build_object('reposted_at', s.created_at)
           || case when s.quote then '{}'::jsonb else jsonb_build_object('reposter',
                jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name)) end
         order by s.created_at desc, s.post_id desc), '[]'::jsonb)
    from shown s join public.profiles p on p.id = p_profile
   where s.post is not null;
$$;
revoke all on function public.profile_reposts(uuid, int) from public, anon;
grant execute on function public.profile_reposts(uuid, int) to authenticated;
notify pgrst, 'reload schema';
