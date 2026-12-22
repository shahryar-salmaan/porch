-- 061: story highlights. Keep good stories on your profile after their 24 hours, in named
-- groups (like "Trip", "Eid"). Each story keeps its own audience: a friends-only story in a
-- highlight is still seen only by friends, a close-friends story only by close friends.
-- Blocked people and private profiles work as for stories. Safe to run more than once.

create table if not exists public.story_highlights (
  id         bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  title      text not null check (char_length(btrim(title)) between 1 and 30),
  created_at timestamptz not null default now()
);
create index if not exists story_highlights_profile_idx on public.story_highlights (profile_id, created_at);

create table if not exists public.story_highlight_items (
  highlight_id bigint not null references public.story_highlights(id) on delete cascade,
  story_id     bigint not null references public.stories(id) on delete cascade,
  added_at     timestamptz not null default now(),
  primary key (highlight_id, story_id)
);
create index if not exists story_highlight_items_story_idx on public.story_highlight_items (story_id);

alter table public.story_highlights enable row level security;
alter table public.story_highlight_items enable row level security;

-- Highlights are read through profile_highlights() and highlight_stories() below, which apply
-- each story's audience. Direct access is for the owner only (to make and change them).
drop policy if exists "see your highlights" on public.story_highlights;
create policy "see your highlights" on public.story_highlights for select to authenticated
  using (public.owns(profile_id));
drop policy if exists "make highlights" on public.story_highlights;
create policy "make highlights" on public.story_highlights for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned()
              and (select count(*) from public.story_highlights h where h.profile_id = story_highlights.profile_id) < 30);
drop policy if exists "rename highlights" on public.story_highlights;
create policy "rename highlights" on public.story_highlights for update to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id));
drop policy if exists "remove highlights" on public.story_highlights;
create policy "remove highlights" on public.story_highlights for delete to authenticated
  using (public.owns(profile_id));
revoke all on public.story_highlights from anon;
grant select, insert, delete on public.story_highlights to authenticated;
revoke update on public.story_highlights from authenticated;
grant update (title) on public.story_highlights to authenticated;

-- How many stories a highlight holds (a policy can't count its own table directly).
create or replace function public.highlight_size(p_highlight bigint)
returns int language sql stable security definer set search_path = public as $$
  select count(*)::int from public.story_highlight_items where highlight_id = p_highlight;
$$;
revoke execute on function public.highlight_size(bigint) from public, anon;
grant execute on function public.highlight_size(bigint) to authenticated;

drop policy if exists "see your highlight stories" on public.story_highlight_items;
create policy "see your highlight stories" on public.story_highlight_items for select to authenticated
  using (exists (select 1 from public.story_highlights h where h.id = highlight_id and public.owns(h.profile_id)));
-- only your own stories, into your own highlight, up to 100 in each
drop policy if exists "add highlight stories" on public.story_highlight_items;
create policy "add highlight stories" on public.story_highlight_items for insert to authenticated
  with check (exists (select 1 from public.story_highlights h join public.stories s on s.profile_id = h.profile_id
                      where h.id = highlight_id and s.id = story_id and public.owns(h.profile_id))
              and not public.is_banned()
              and public.highlight_size(highlight_id) < 100);
drop policy if exists "remove highlight stories" on public.story_highlight_items;
create policy "remove highlight stories" on public.story_highlight_items for delete to authenticated
  using (exists (select 1 from public.story_highlights h where h.id = highlight_id and public.owns(h.profile_id)));
revoke all on public.story_highlight_items from anon;
revoke update on public.story_highlight_items from authenticated;
grant select, insert, delete on public.story_highlight_items to authenticated;

-- May the viewer see this story in a highlight? The story rule without the 24 hours.
create or replace function public.can_see_highlight_story(p_viewer uuid, s public.stories)
returns boolean language sql stable security definer set search_path = public as $$
  select s.profile_id = p_viewer
      or (not public.blocked_either(p_viewer, s.profile_id)
          and public.can_see_private(p_viewer, s.profile_id)
          and case s.audience
                when 'everyone' then true
                when 'close_friends' then exists (select 1 from public.close_friends c
                                                  where c.owner_id = s.profile_id and c.friend_id = p_viewer)
                else public.are_friends(p_viewer, s.profile_id)
              end);
$$;
revoke execute on function public.can_see_highlight_story(uuid, public.stories) from public, anon, authenticated;

-- The stories in one highlight that you may see, oldest first.
create or replace function public.highlight_stories(p_highlight bigint)
returns table (id bigint, profile_id uuid, image_url text, text_body text, bg text, audience text, created_at timestamptz)
language sql stable security definer set search_path = public as $$
  select s.id, s.profile_id, s.image_url, s.text_body, s.bg, s.audience, s.created_at
  from public.story_highlight_items i
  join public.story_highlights h on h.id = i.highlight_id
  join public.stories s on s.id = i.story_id and s.profile_id = h.profile_id
  where i.highlight_id = p_highlight and public.can_see_highlight_story(public.me(), s)
  order by s.created_at, s.id
  limit 100;
$$;
revoke execute on function public.highlight_stories(bigint) from public, anon;
grant execute on function public.highlight_stories(bigint) to authenticated;

-- Someone's highlights, newest first, with a cover picture: only those with at least one
-- story you may see (the owner sees all, even empty ones).
create or replace function public.profile_highlights(p_profile uuid)
returns table (id bigint, title text, cover_image text, cover_text text, cover_bg text, story_count int)
language sql stable security definer set search_path = public as $$
  select h.id, h.title, c.image_url, left(c.text_body, 40), c.bg, coalesce(n.cnt, 0)::int
  from public.story_highlights h
  left join lateral (
    select count(*) as cnt from public.story_highlight_items i join public.stories s on s.id = i.story_id
    where i.highlight_id = h.id and s.profile_id = h.profile_id and public.can_see_highlight_story(public.me(), s)
  ) n on true
  left join lateral (
    select s.image_url, s.text_body, s.bg from public.story_highlight_items i join public.stories s on s.id = i.story_id
    where i.highlight_id = h.id and s.profile_id = h.profile_id and public.can_see_highlight_story(public.me(), s)
    order by s.created_at desc limit 1
  ) c on true
  where h.profile_id = p_profile
    and (public.owns(p_profile) or coalesce(n.cnt, 0) > 0)
  order by h.created_at desc
  limit 30;
$$;
revoke execute on function public.profile_highlights(uuid) from public, anon;
grant execute on function public.profile_highlights(uuid) to authenticated;
