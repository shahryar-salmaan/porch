-- ============================================================
-- 016: choose your own reactions, like Messenger.
-- Reactions on posts, comments and messages can be any emoji, not only the five
-- built-in ones, and everyone can save the set they want to see in their picker.
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- Safe to run more than once.
-- ============================================================

-- ------------------------------------------------------------------ 1. what counts as a reaction
-- The old names ('love', 'haha', ...) keep working for older app versions.
-- Anything else must be a short emoji: no letters, numbers, spaces or symbols like < >.
create or replace function public.is_reaction(t text)
returns boolean language sql immutable parallel safe set search_path = public as $$
  select t in ('like', 'love', 'haha', 'wow', 'sad', 'angry')
      or coalesce(t ~ '^[\u00A9\u00AE\u203C\u2049\u2122\u2139\u2194-\u2BFF\u3030\u303D\u3297\u3299\uFE0F\u200D\u20E3\U0001F000-\U0001FAFF\U000E0020-\U000E007F]{1,16}$', false)
$$;
revoke all on function public.is_reaction(text) from public;
grant execute on function public.is_reaction(text) to anon, authenticated, service_role;

alter table public.likes drop constraint if exists likes_kind_check;
alter table public.likes drop constraint if exists likes_reaction_check;
alter table public.likes add constraint likes_reaction_check check (public.is_reaction(kind));

alter table public.message_reactions drop constraint if exists message_reactions_emoji_check;
alter table public.message_reactions drop constraint if exists message_reactions_reaction_check;
alter table public.message_reactions add constraint message_reactions_reaction_check check (public.is_reaction(emoji));

alter table public.comment_reactions drop constraint if exists comment_reactions_emoji_check;
alter table public.comment_reactions drop constraint if exists comment_reactions_reaction_check;
alter table public.comment_reactions add constraint comment_reactions_reaction_check check (public.is_reaction(emoji));

-- ------------------------------------------------------------------ 2. your reaction set
-- The emojis in your picker, in order; the first is what a single tap gives.
-- Private: only the profile's owner can read or change it.
create or replace function public.is_reaction_set(a text[])
returns boolean language sql immutable parallel safe set search_path = public as $$
  select a is not null
     and cardinality(a) between 1 and 7
     and array_position(a, null) is null
     and (select bool_and(public.is_reaction(x)) from unnest(a) x)
     and (select count(distinct x) from unnest(a) x) = cardinality(a)
$$;
revoke all on function public.is_reaction_set(text[]) from public;
grant execute on function public.is_reaction_set(text[]) to anon, authenticated, service_role;

create table if not exists public.reaction_sets (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  emojis     text[] not null check (public.is_reaction_set(emojis)),
  updated_at timestamptz not null default now()
);
alter table public.reaction_sets enable row level security;

drop policy if exists "see your reaction set" on public.reaction_sets;
create policy "see your reaction set" on public.reaction_sets for select to authenticated
  using (public.owns(profile_id));
drop policy if exists "save your reaction set" on public.reaction_sets;
create policy "save your reaction set" on public.reaction_sets for insert to authenticated
  with check (public.owns(profile_id));
drop policy if exists "change your reaction set" on public.reaction_sets;
create policy "change your reaction set" on public.reaction_sets for update to authenticated
  using (public.owns(profile_id)) with check (public.owns(profile_id));
drop policy if exists "reset your reaction set" on public.reaction_sets;
create policy "reset your reaction set" on public.reaction_sets for delete to authenticated
  using (public.owns(profile_id));

revoke all on public.reaction_sets from anon;
revoke update on public.reaction_sets from authenticated;
grant select, insert, delete on public.reaction_sets to authenticated;
grant update (emojis, updated_at) on public.reaction_sets to authenticated;
