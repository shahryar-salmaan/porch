-- 087: feed controls, like Facebook.
--   Hide post: that post leaves your feeds (For You, Friends, Following).
--   Snooze: someone's posts leave your feeds for 30 days (they aren't told; you stay friends).
-- Private to you. Profiles, groups and a post's own page still show everything you may see.
-- Safe to run more than once.

create table if not exists public.feed_hides (
  viewer     uuid   not null references public.profiles (id) on delete cascade,
  post_id    bigint not null references public.posts (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (viewer, post_id)
);
create table if not exists public.feed_snoozes (
  viewer     uuid not null references public.profiles (id) on delete cascade,
  author     uuid not null references public.profiles (id) on delete cascade,
  until      timestamptz not null,
  primary key (viewer, author),
  check (viewer <> author)
);
create index if not exists feed_hides_post_idx on public.feed_hides (post_id);
create index if not exists feed_snoozes_author_idx on public.feed_snoozes (author);

alter table public.feed_hides enable row level security;
alter table public.feed_snoozes enable row level security;
revoke all on public.feed_hides, public.feed_snoozes from public, anon, authenticated;
grant select, insert, delete on public.feed_hides to authenticated;
grant select, insert, update, delete on public.feed_snoozes to authenticated;

drop policy if exists "your hidden posts" on public.feed_hides;
create policy "your hidden posts" on public.feed_hides for all to authenticated
  using (public.owns(viewer)) with check (public.owns(viewer));
drop policy if exists "your snoozes" on public.feed_snoozes;
create policy "your snoozes" on public.feed_snoozes for all to authenticated
  using (public.owns(viewer))
  with check (public.owns(viewer) and until <= now() + interval '31 days');

-- The feeds leave out what you hid or snoozed. Added to feed_posts (078) in place, so the
-- rest of the tuned function stays exactly as it is.
do $$
declare
  fn regprocedure := 'public.feed_posts(text,timestamptz,int,uuid,uuid,bigint,int)'::regprocedure;
  def text := pg_get_functiondef(fn);
  marker text := '       -- the posts rules: one check per post (078)';
begin
  if position('feed_hides' in def) > 0 then return; end if;
  if position(marker in def) = 0 then raise exception 'feed_posts changed: marker not found'; end if;
  def := replace(def, marker,
'       -- (087) feeds only: not posts you hid, not people you snoozed
       and (p_post is not null or p_author is not null or p_community is not null or (
             not exists (select 1 from public.feed_hides h where h.viewer = (select id from me) and h.post_id = po.id)
         and not exists (select 1 from public.feed_snoozes z where z.viewer = (select id from me)
                           and z.author = po.author_id and z.until > now())))
' || marker);
  execute def;
end $$;
