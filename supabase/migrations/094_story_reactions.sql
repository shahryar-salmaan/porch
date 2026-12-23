-- 094: reactions on stories. One reaction per person on each story, which they can change or take
-- back. Only the person whose story it is (and whoever reacted) can see it. Before this, a reaction
-- was only a chat message, so "Seen by" couldn't show who reacted. Safe to run more than once.

create table if not exists public.story_reactions (
  story_id   bigint not null references public.stories(id) on delete cascade,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  emoji      text not null,
  created_at timestamptz not null default now(),
  primary key (story_id, profile_id),
  constraint story_reactions_emoji_check check (public.is_reaction(emoji))
);
create index if not exists story_reactions_profile_idx on public.story_reactions (profile_id);
alter table public.story_reactions enable row level security;

drop policy if exists "see reactions on your stories, and your own" on public.story_reactions;
create policy "see reactions on your stories, and your own" on public.story_reactions for select to authenticated
  using (public.owns(profile_id)
         or exists (select 1 from public.stories s where s.id = story_id and public.owns(s.profile_id)));

-- "exists (stories)" goes through the stories rules, so only a story you may see now can be reacted to
drop policy if exists "react to stories you can see" on public.story_reactions;
create policy "react to stories you can see" on public.story_reactions for insert to authenticated
  with check (profile_id = (select public.me()) and not public.is_banned()
              and exists (select 1 from public.stories s where s.id = story_id
                          and not public.owns(s.profile_id) and not public.blocked_either(profile_id, s.profile_id)));
drop policy if exists "change your story reaction" on public.story_reactions;
create policy "change your story reaction" on public.story_reactions for update to authenticated
  using (profile_id = (select public.me()))
  with check (profile_id = (select public.me()) and not public.is_banned()
              and exists (select 1 from public.stories s where s.id = story_id
                          and not public.owns(s.profile_id) and not public.blocked_either(profile_id, s.profile_id)));
drop policy if exists "take back your story reaction" on public.story_reactions;
create policy "take back your story reaction" on public.story_reactions for delete to authenticated
  using (public.owns(profile_id));

revoke all on public.story_reactions from anon, authenticated;
grant select, insert, delete on public.story_reactions to authenticated;
grant update (story_id, profile_id, emoji) on public.story_reactions to authenticated;
