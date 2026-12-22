-- 060: muted words. Each profile keeps a private list of words or phrases; posts and
-- comments that contain one are folded away for that person (in the app, with "Show anyway").
-- Nothing is deleted or hidden for anyone else. Only the owner can read or change the list.
-- Safe to run more than once.

create table if not exists public.muted_words (
  owner_id   uuid not null references public.profiles(id) on delete cascade,
  word       text not null check (char_length(word) between 2 and 40 and word = lower(btrim(word))),
  created_at timestamptz not null default now(),
  primary key (owner_id, word)
);
alter table public.muted_words enable row level security;

drop policy if exists "see your muted words" on public.muted_words;
create policy "see your muted words" on public.muted_words for select to authenticated
  using (public.owns(owner_id));
-- at most 100 words each
drop policy if exists "add muted words" on public.muted_words;
create policy "add muted words" on public.muted_words for insert to authenticated
  with check (public.owns(owner_id)
              and (select count(*) from public.muted_words m where m.owner_id = muted_words.owner_id) < 100);
drop policy if exists "remove muted words" on public.muted_words;
create policy "remove muted words" on public.muted_words for delete to authenticated
  using (public.owns(owner_id));
revoke update on public.muted_words from anon, authenticated;
grant select, insert, delete on public.muted_words to authenticated;

-- Also: you may read your own poll votes, so "Download your data" can include them.
-- (Other people's votes stay private: they only ever see totals.)
drop policy if exists "see your own votes" on public.poll_votes;
create policy "see your own votes" on public.poll_votes for select to authenticated
  using (public.owns(profile_id));
grant select on public.poll_votes to authenticated;
