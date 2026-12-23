-- 092: favourite stickers. A favourite is either one of Porch's own stickers (kept by name, like
-- 'mishti-hi') or a sticker picture (its address, as in my_stickers). Private to you, the same on
-- every device. Up to 100 each. Safe to run more than once.

create table if not exists public.favourite_stickers (
  profile_id uuid not null references public.profiles(id) on delete cascade,
  sticker    text not null check (length(sticker) <= 300 and (sticker ~ '^[a-z]{2,20}-[a-z0-9]{1,30}$'
    or sticker ~ '^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/photos/[0-9a-f-]{36}/stickers/[A-Za-z0-9_-]+[.](webp|png|gif)$')),
  created_at timestamptz not null default now(),
  primary key (profile_id, sticker)
);
alter table public.favourite_stickers enable row level security;

drop policy if exists "see your favourite stickers" on public.favourite_stickers;
create policy "see your favourite stickers" on public.favourite_stickers for select to authenticated using (public.owns(profile_id));
drop policy if exists "add favourite stickers" on public.favourite_stickers;
create policy "add favourite stickers" on public.favourite_stickers for insert to authenticated with check (public.owns(profile_id) and not public.is_banned());
drop policy if exists "remove favourite stickers" on public.favourite_stickers;
create policy "remove favourite stickers" on public.favourite_stickers for delete to authenticated using (public.owns(profile_id));
revoke all on public.favourite_stickers from anon, authenticated;
grant select, insert, delete on public.favourite_stickers to authenticated;

create or replace function public.favourite_stickers_limit()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from public.favourite_stickers where profile_id = new.profile_id) >= 100 then
    raise exception 'too_many_favourite_stickers' using hint = 'You can keep up to 100 favourite stickers.';
  end if;
  return new;
end;
$$;
revoke execute on function public.favourite_stickers_limit() from public, anon, authenticated;
drop trigger if exists favourite_stickers_limit on public.favourite_stickers;
create trigger favourite_stickers_limit before insert on public.favourite_stickers
  for each row execute function public.favourite_stickers_limit();
