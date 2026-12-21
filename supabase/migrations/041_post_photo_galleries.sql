-- Apply after 040. The first photo stays in image_url for older clients.
begin;

alter table public.posts add column if not exists additional_image_urls text[] not null default '{}';
alter table public.posts drop constraint if exists posts_photo_gallery_check;
alter table public.posts add constraint posts_photo_gallery_check check (
  public.photo_gallery_matches(image_url, additional_image_urls,
    '^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/photos/'
    || author_id::text || '/[a-zA-Z0-9_-]+[.](jpg|jpeg|png|webp|gif)$')
);

-- Reuse the current feed's visibility, ranking and paging. Look up galleries only for that page.
create or replace function public.feed_posts_with_photos(
  p_tab text default 'for_you', p_before timestamptz default null, p_limit int default 20,
  p_author uuid default null, p_community uuid default null, p_post bigint default null,
  p_offset int default 0
)
returns jsonb language sql stable security invoker set search_path = public as $$
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality') || jsonb_build_object('additional_image_urls', p.additional_image_urls)
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  join public.posts p on p.id = f.id;
$$;
revoke execute on function public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts_with_photos(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;

commit;
