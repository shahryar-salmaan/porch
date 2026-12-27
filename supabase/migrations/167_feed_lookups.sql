begin;
-- 167: Reuse relationships for ranking, and skip empty poll lookups.
-- Apply a narrow patch so we never overwrite unrelated changes to feed_posts.
set local lock_timeout = '1s';
do $patch$
declare
  src text := pg_get_functiondef('public.feed_posts(text,timestamptz,integer,uuid,uuid,bigint,integer)'::regprocedure);
  old_rel text := $old$when public.are_friends((select id from me), b.author_id) then
                  case when exists(select from public.follows f where f.follower=(select id from me)
                    and f.followee=b.author_id and f.status='accepted') then 'friend' else 'unfollowed' end
                when exists (select 1 from public.follows f where f.follower = (select id from me)
                               and f.followee = b.author_id and f.status = 'accepted') then 'follow'$old$;
  new_rel text := $new$when b.author_id in (select id from feed_friends) then
                  case when b.author_id in (select id from people) then 'friend' else 'unfollowed' end
                when b.author_id in (select id from people) then 'follow'$new$;
begin
  if strpos(src, new_rel) > 0 and strpos(src, 'feed_friends as materialized') > 0 then
    return;
  end if;
  if strpos(src, old_rel) = 0 or strpos(src, '  facts as materialized (') = 0 then
    raise exception 'Unexpected feed_posts definition. Review ranking before applying 167.';
  end if;
  src := replace(src, '  facts as materialized (', $cte$  -- Only ranking uses this set. All visibility checks above stay in place.
  feed_friends as materialized (
    select case when f.requester = m.id then f.addressee else f.requester end as id
      from public.friendships f cross join me m
     where f.status = 'accepted' and (f.requester = m.id or f.addressee = m.id)
  ),
  facts as materialized ($cte$);
  execute replace(src, old_rel, new_rel);
end
$patch$;

CREATE OR REPLACE FUNCTION public.feed_posts_with_photos(p_tab text DEFAULT 'for_you'::text, p_before timestamp with time zone DEFAULT NULL::timestamp with time zone, p_limit integer DEFAULT 20, p_author uuid DEFAULT NULL::uuid, p_community uuid DEFAULT NULL::uuid, p_post bigint DEFAULT NULL::bigint, p_offset integer DEFAULT 0)
 RETURNS jsonb
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
  with viewer as materialized (select public.me() as id)
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality')
    || jsonb_build_object('additional_image_urls', p.additional_image_urls, 'video', p.video, 'bookmark_id', b.id,
                          'poll', case when pp.post_id is not null then public.poll_view(f.id) end,
                          'gift_coins', coalesce(g.coins, 0))
    -- (110) For You only: when this visit began (sent back for the next page), whether the post is one you
    -- saw before, and whether it is back because people wrote new comments
    || case when p_post is null and p_author is null and p_community is null and coalesce(p_tab, '') not in ('friends', 'following')
            then jsonb_build_object('ranked_at', vi.at, 'again', f.score between -1000000 and -500000,
                 'back', f.score > -5000 and exists (select 1 from public.post_views v join public.comments c on c.post_id = v.post_id
                          where v.post_id = f.id and v.profile_id = q.me and v.first_seen < vi.at
                            and c.author_id <> v.profile_id and /* (126) */ c.created_at < vi.at and c.created_at > greatest(case when v.last_seen >= vi.at then case when v.prev_seen < vi.at then v.prev_seen else v.first_seen end else v.last_seen end, (select max(o.created_at) from public.comments o where o.post_id = v.post_id and o.author_id = v.profile_id))),
                 -- (112) a post to ask "Interested?" about: new to you, by someone you don't follow and gave no answer about
                 -- lately; not after three answers in a day. The app asks about one now and then.
                 'ask', f.score > -5000 and f.my_reaction is null and q.few and f.author_id <> q.me
                        and not exists (select 1 from public.follows w where w.follower = q.me and w.followee = f.author_id)
                        and not exists (select 1 from public.post_views v where v.post_id = f.id and v.profile_id = q.me and v.first_seen < vi.at)
                        and not exists (select 1 from public.feed_interest w where w.viewer = q.me and w.author = f.author_id and w.created_at > now() - interval '30 days'))
            else '{}'::jsonb end
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  cross join (select case when p_before is null then now() - interval '15 minutes' else greatest(least(p_before, now()), now() - interval '1 day') end as at) vi
  cross join (select m.id as me, (select count(*) from public.feed_interest w where w.viewer = m.id and w.created_at > now() - interval '20 hours') < 3 as few
                from viewer m) q
  join public.posts p on p.id = f.id
  -- post_polls.post_id is the primary key. Only a real poll needs the permission-checked helper.
  left join public.post_polls pp on pp.post_id = f.id
  left join public.post_gift_totals g on g.post_id = f.id
  left join public.post_bookmarks b on b.post_id = f.id and b.profile_id = q.me;
$function$;
revoke all on function public.feed_posts(text,timestamptz,integer,uuid,uuid,bigint,integer) from public, anon;
grant execute on function public.feed_posts(text,timestamptz,integer,uuid,uuid,bigint,integer) to authenticated;
revoke all on function public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer) from public, anon;
grant execute on function public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer) to authenticated;
commit;
