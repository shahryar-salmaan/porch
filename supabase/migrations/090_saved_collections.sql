-- 090: collections for saved posts (e.g. "Recipes", "Jobs"). Private, like saving itself.
-- Safe to run more than once.

alter table public.post_bookmarks add column if not exists collection text;
do $$ begin
  alter table public.post_bookmarks add constraint post_bookmarks_collection_ok
    check (collection is null or char_length(btrim(collection)) between 1 and 40);
exception when duplicate_object then null; end $$;
create index if not exists post_bookmarks_collection on public.post_bookmarks(profile_id, collection, id desc) where collection is not null;

grant insert (profile_id, post_id, collection), update (collection) on public.post_bookmarks to authenticated;
drop policy if exists "move own bookmarks" on public.post_bookmarks;
create policy "move own bookmarks" on public.post_bookmarks for update to authenticated
  using (profile_id = (select public.me())) with check (profile_id = (select public.me()));

-- Your saved posts, newest first; p_collection limits them to one collection.
drop function if exists public.saved_posts(bigint, int);
create or replace function public.saved_posts(p_before bigint default null, p_limit int default 20, p_collection text default null)
returns jsonb language sql stable security invoker set search_path = public as $$
  with page as (
    select b.id, b.post_id, b.collection from public.post_bookmarks b
    join public.posts p on p.id = b.post_id
    join public.profiles a on a.id = p.author_id
    where b.profile_id = (select public.me()) and (p_before is null or b.id < p_before)
      and (p_collection is null or b.collection = p_collection)
    order by b.id desc
    limit least(greatest(coalesce(p_limit, 20), 1), 50)
  )
  select coalesce(jsonb_agg((public.feed_posts_with_photos(p_limit := 1, p_post := post_id) -> 0)
                             || jsonb_build_object('collection', collection)
                           order by id desc), '[]'::jsonb)
  from page;
$$;
revoke execute on function public.saved_posts(bigint, int, text) from public, anon;
grant execute on function public.saved_posts(bigint, int, text) to authenticated;

-- Your collections with how many posts each holds.
create or replace function public.saved_collections()
returns table (name text, posts int) language sql stable security invoker set search_path = public as $$
  select collection, count(*)::int from public.post_bookmarks
   where profile_id = (select public.me()) and collection is not null
   group by collection order by max(id) desc;
$$;
revoke execute on function public.saved_collections() from public, anon;
grant execute on function public.saved_collections() to authenticated;
