-- Private, per-profile bookmarks. Saving a post does not change its visibility.
begin;

create table if not exists public.post_bookmarks (
  id bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  post_id bigint not null references public.posts(id) on delete cascade,
  unique (profile_id, post_id)
);
create index if not exists post_bookmarks_profile_recent on public.post_bookmarks(profile_id, id desc);
create index if not exists post_bookmarks_post_id on public.post_bookmarks(post_id);

alter table public.post_bookmarks enable row level security;
revoke all on public.post_bookmarks from public, anon, authenticated;
grant select, delete, insert (profile_id, post_id) on public.post_bookmarks to authenticated;

drop policy if exists "read own bookmarks" on public.post_bookmarks;
create policy "read own bookmarks" on public.post_bookmarks for select to authenticated
using (profile_id = (select public.me()));
drop policy if exists "save visible posts" on public.post_bookmarks;
create policy "save visible posts" on public.post_bookmarks for insert to authenticated
with check (
  profile_id = (select public.me()) and not public.is_banned()
  and exists (select from public.posts where id = post_id)
);
drop policy if exists "delete own bookmarks" on public.post_bookmarks;
create policy "delete own bookmarks" on public.post_bookmarks for delete to authenticated
using (profile_id = (select public.me()));

create or replace function public.feed_posts_with_photos(
  p_tab text default 'for_you', p_before timestamptz default null, p_limit int default 20,
  p_author uuid default null, p_community uuid default null, p_post bigint default null,
  p_offset int default 0
)
returns jsonb language sql stable security invoker set search_path = public as $$
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality')
    || jsonb_build_object('additional_image_urls', p.additional_image_urls, 'bookmark_id', b.id)
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  join public.posts p on p.id = f.id
  left join public.post_bookmarks b on b.post_id = f.id and b.profile_id = (select public.me());
$$;
revoke execute on function public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;

create or replace function public.saved_posts(p_before bigint default null, p_limit int default 20)
returns jsonb language sql stable security invoker set search_path = public as $$
  with page as (
    select b.id, b.post_id from public.post_bookmarks b
    join public.posts p on p.id = b.post_id
    join public.profiles a on a.id = p.author_id
    where b.profile_id = (select public.me()) and (p_before is null or b.id < p_before)
    order by b.id desc
    limit least(greatest(coalesce(p_limit, 20), 1), 50)
  )
  select coalesce(jsonb_agg(public.feed_posts_with_photos(p_limit := 1, p_post := post_id) -> 0
                           order by id desc), '[]'::jsonb)
  from page;
$$;
revoke execute on function public.saved_posts(bigint, int) from public, anon;
grant execute on function public.saved_posts(bigint, int) to authenticated;

commit;
