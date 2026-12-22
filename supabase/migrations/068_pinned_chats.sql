-- 068: pin up to 5 chats to the top of your chat list. Private to you; on all your devices.
-- Safe to run more than once.

create table if not exists public.pinned_chats (
  profile_id uuid not null references public.profiles(id) on delete cascade,
  chat_id    uuid not null references public.chats(id) on delete cascade,
  pinned_at  timestamptz not null default now(),
  primary key (profile_id, chat_id)
);
alter table public.pinned_chats enable row level security;

drop policy if exists "see your pins" on public.pinned_chats;
create policy "see your pins" on public.pinned_chats for select to authenticated using (public.owns(profile_id));
drop policy if exists "pin your chats" on public.pinned_chats;
create policy "pin your chats" on public.pinned_chats for insert to authenticated
  with check (public.owns(profile_id) and not public.is_banned()
              and exists (select 1 from public.chat_members m where m.chat_id = pinned_chats.chat_id and m.profile_id = pinned_chats.profile_id));
drop policy if exists "unpin your chats" on public.pinned_chats;
create policy "unpin your chats" on public.pinned_chats for delete to authenticated using (public.owns(profile_id));
revoke all on public.pinned_chats from anon, authenticated;
grant select, insert, delete on public.pinned_chats to authenticated;

-- At most 5 pins per profile.
create or replace function public.pinned_chats_limit()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from public.pinned_chats where profile_id = new.profile_id) >= 5 then
    raise exception 'too_many_pins' using hint = 'You can pin up to 5 chats.';
  end if;
  return new;
end;
$$;
revoke execute on function public.pinned_chats_limit() from public, anon, authenticated;
drop trigger if exists pinned_chats_limit on public.pinned_chats;
create trigger pinned_chats_limit before insert on public.pinned_chats for each row execute function public.pinned_chats_limit();
