-- Saved posts are private to the active profile. Bookmarks do not grant access to posts.
begin;

create table if not exists public.saved_posts (
  id bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  post_id bigint not null references public.posts(id) on delete cascade,
  unique (profile_id, post_id)
);
create index if not exists saved_posts_profile_recent_idx on public.saved_posts (profile_id, id desc);
create index if not exists saved_posts_post_idx on public.saved_posts (post_id);

alter table public.saved_posts enable row level security;
revoke all on public.saved_posts from public, anon, authenticated;
grant select, delete on public.saved_posts to authenticated;
grant insert (profile_id, post_id) on public.saved_posts to authenticated;

drop policy if exists "read own visible saved posts" on public.saved_posts;
create policy "read own visible saved posts" on public.saved_posts for select to authenticated
using (
  profile_id = (select public.me())
  and exists (select 1 from public.posts p where p.id = saved_posts.post_id)
);

drop policy if exists "save visible post as active profile" on public.saved_posts;
create policy "save visible post as active profile" on public.saved_posts for insert to authenticated
with check (
  profile_id = (select public.me())
  and exists (select 1 from public.posts p where p.id = saved_posts.post_id)
);

drop policy if exists "remove own saved post" on public.saved_posts;
create policy "remove own saved post" on public.saved_posts for delete to authenticated
using (profile_id = (select public.me()));

commit;
