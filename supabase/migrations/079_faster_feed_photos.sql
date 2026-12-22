-- 079: the feed wrapper that adds photos, saved-post marks and polls, faster.
--
-- feed_posts_with_photos ran with the caller's rights, so the database checked "may this person see
-- this post?" a second time for every post the feed had already allowed (about 60-90 ms per load,
-- and it doubled a profile's posts). It now runs with the database's rights, like feed_posts:
--   - the posts come only from feed_posts, which applies every privacy rule (078);
--   - bookmarks: only your own (b.profile_id = me());
--   - polls: poll_view checks visibility itself and never shows who voted.
-- Who can see what does not change. Safe to run more than once.

create or replace function public.feed_posts_with_photos(p_tab text default 'for_you', p_before timestamptz default null, p_limit int default 20, p_author uuid default null, p_community uuid default null, p_post bigint default null, p_offset int default 0)
returns jsonb
language sql
stable
security definer
set search_path to 'public'
as $function$
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality')
    || jsonb_build_object('additional_image_urls', p.additional_image_urls, 'bookmark_id', b.id,
                          'poll', public.poll_view(f.id))   -- null when the post has no poll (a quick key lookup)
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  join public.posts p on p.id = f.id
  left join public.post_bookmarks b on b.post_id = f.id and b.profile_id = (select public.me());
$function$;

revoke execute on function public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;
