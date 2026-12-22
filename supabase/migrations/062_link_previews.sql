-- 062: link previews. The first time someone shares a link, the link-preview Edge Function
-- reads the page's title, description and picture once and keeps them here; everyone who
-- sees the link afterwards reads the kept copy. Safe to run more than once.

create table if not exists public.link_previews (
  url         text primary key check (char_length(url) <= 2000 and url ~ '^https?://'),
  ok          boolean not null default false,      -- false: the page had nothing to show (no card)
  title       text check (char_length(title) <= 300),
  description text check (char_length(description) <= 500),
  image       text check (image is null or (char_length(image) <= 2000 and image ~ '^https://')),
  site        text check (char_length(site) <= 100),
  fetched_at  timestamptz not null default now()
);
alter table public.link_previews enable row level security;
-- Everyone signed in may read previews; only the Edge Function (service role) writes them.
drop policy if exists "read link previews" on public.link_previews;
create policy "read link previews" on public.link_previews for select to authenticated using (true);
revoke all on public.link_previews from anon, authenticated;
grant select on public.link_previews to authenticated;

-- How many new pages each person may have fetched: 60 an hour, so nobody can use the
-- function to hammer other websites. Called by the Edge Function with the caller's login.
create table if not exists public.link_preview_requests (
  profile_id uuid not null references public.profiles(id) on delete cascade,
  at         timestamptz not null default now()
);
create index if not exists link_preview_requests_idx on public.link_preview_requests (profile_id, at);
alter table public.link_preview_requests enable row level security;
revoke all on public.link_preview_requests from anon, authenticated;

create or replace function public.claim_link_preview()
returns boolean language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() then return false; end if;
  delete from public.link_preview_requests where at < now() - interval '1 day';
  if (select count(*) from public.link_preview_requests where profile_id = v_me and at > now() - interval '1 hour') >= 60 then
    return false;
  end if;
  insert into public.link_preview_requests (profile_id) values (v_me);
  return true;
end;
$$;
revoke execute on function public.claim_link_preview() from public, anon;
grant execute on function public.claim_link_preview() to authenticated;
