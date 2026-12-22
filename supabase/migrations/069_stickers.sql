-- 069: your own stickers. A sticker is a small square picture in your public photos folder
-- (photos/<profile>/stickers/...). Your collection is private; a sticker you send is seen by the chat,
-- and anyone in it can save it to their own collection. Up to 300 each. Safe to run more than once.

create table if not exists public.my_stickers (
  id         bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  url        text not null check (url ~ '^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/photos/[0-9a-f-]{36}/stickers/[A-Za-z0-9_-]+[.](webp|png|gif)$'),
  created_at timestamptz not null default now(),
  unique (profile_id, url)
);
create index if not exists my_stickers_profile_idx on public.my_stickers (profile_id, created_at desc);
alter table public.my_stickers enable row level security;

drop policy if exists "see your stickers" on public.my_stickers;
create policy "see your stickers" on public.my_stickers for select to authenticated using (public.owns(profile_id));
drop policy if exists "add stickers" on public.my_stickers;
create policy "add stickers" on public.my_stickers for insert to authenticated with check (public.owns(profile_id) and not public.is_banned());
drop policy if exists "remove stickers" on public.my_stickers;
create policy "remove stickers" on public.my_stickers for delete to authenticated using (public.owns(profile_id));
revoke all on public.my_stickers from anon, authenticated;
grant select, insert, delete on public.my_stickers to authenticated;

create or replace function public.my_stickers_limit()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from public.my_stickers where profile_id = new.profile_id) >= 300 then
    raise exception 'too_many_stickers' using hint = 'You can keep up to 300 stickers.';
  end if;
  return new;
end;
$$;
revoke execute on function public.my_stickers_limit() from public, anon, authenticated;
drop trigger if exists my_stickers_limit on public.my_stickers;
create trigger my_stickers_limit before insert on public.my_stickers for each row execute function public.my_stickers_limit();
