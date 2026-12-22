-- 055: Hashtags.
--
-- Write #anything in a post (English or Bangla) and it becomes a link to every
-- post with that tag that you are allowed to see. Search shows the tags people
-- used most this week.
--
-- Safe to run more than once.

begin;

-- The tags in a piece of text: lower case, no duplicates, at most 10.
-- A tag is "#" followed by letters, numbers or marks (so Bangla works), up to 50.
create or replace function public.hashtags_in(p_text text)
returns text[] language sql immutable parallel safe set search_path = '' as $$
  select coalesce(array(
    select distinct lower(m[1])
      from regexp_matches(coalesce(p_text, ''),
        '(?:^|[^[:alnum:]_&/#])#((?:[^[:space:][:punct:]।॥“”‘’…]|_){1,50})', 'g') as m
     where m[1] !~ '^[0-9]+$'          -- "#1" is not a tag
     limit 10
  ), '{}');
$$;
grant execute on function public.hashtags_in(text) to authenticated;

alter table public.posts add column if not exists tags text[]
  generated always as (public.hashtags_in(body)) stored;
create index if not exists posts_tags_idx on public.posts using gin (tags);

-- Posts with a tag, newest first, that you may see (same rules as the feed).
create or replace function public.tag_posts(p_tag text, p_before bigint default null, p_limit int default 20)
returns jsonb language sql stable security invoker set search_path = public as $$
  with page as (
    select p.id from public.posts p
     where p.tags @> array[lower(trim(leading '#' from coalesce(p_tag, '')))]
       and (p_before is null or p.id < p_before)
     order by p.id desc
     limit least(greatest(coalesce(p_limit, 20), 1), 50)
  )
  select coalesce(jsonb_agg(x.post order by x.id desc), '[]'::jsonb)
    from (select page.id, public.feed_posts_with_photos(p_limit := 1, p_post := page.id) -> 0 as post from page) x
   where x.post is not null;
$$;
revoke execute on function public.tag_posts(text, bigint, int) from public, anon;
grant execute on function public.tag_posts(text, bigint, int) to authenticated;

-- The tags used most in the last few days, in public posts by public profiles,
-- by at least two different people (one person can't make a tag trend alone).
create or replace function public.trending_tags(p_days int default 7, p_limit int default 10)
returns table (tag text, posts bigint, people bigint)
language sql stable security definer set search_path = public as $$
  select t.tag, count(*) as posts, count(distinct p.author_id) as people
    from public.posts p
    join public.profiles a on a.id = p.author_id
    cross join lateral unnest(p.tags) as t(tag)
   where p.created_at > now() - make_interval(days => least(greatest(coalesce(p_days, 7), 1), 30))
     and p.audience = 'public' and p.community_id is null
     and not a.is_private and not a.is_bot
     and not public.owner_banned(p.author_id)
     and not public.blocked_either(public.me(), p.author_id)
   group by t.tag
  having count(distinct p.author_id) >= 2
   order by count(distinct p.author_id) desc, count(*) desc, t.tag
   limit least(greatest(coalesce(p_limit, 10), 1), 30);
$$;
revoke execute on function public.trending_tags(int, int) from public, anon;
grant execute on function public.trending_tags(int, int) to authenticated;

commit;
