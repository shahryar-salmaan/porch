-- 064: friendship streaks, like Snapchat's 🔥. In a one-to-one chat, a day counts when both
-- of you send at least one message that day (Bangladesh time). Days in a row make the streak;
-- a day without both of you ends it. Safe to run more than once.

create table if not exists public.chat_streaks (
  chat_id     uuid primary key references public.chats(id) on delete cascade,
  days        int not null default 0,
  streak_day  date,          -- the last day that counted
  a_id        uuid, a_day date,   -- the two people and the last day each sent something
  b_id        uuid, b_day date,
  best        int not null default 0
);
alter table public.chat_streaks enable row level security;
-- The two people in the chat can see it; nobody can change it by hand.
drop policy if exists "see your chat streaks" on public.chat_streaks;
create policy "see your chat streaks" on public.chat_streaks for select to authenticated
  using (public.owns(a_id) or public.owns(b_id));
revoke all on public.chat_streaks from anon, authenticated;
grant select (chat_id, days, streak_day, best) on public.chat_streaks to authenticated;
-- (a_id/b_id are needed by the policy only; reading them shows nothing new to the two people)
grant select (a_id, b_id) on public.chat_streaks to authenticated;

create or replace function public.messages_streak()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_today date := (new.created_at at time zone 'Asia/Dhaka')::date;
  s public.chat_streaks;
  v_other uuid;
begin
  if new.sender_id is null then return null; end if;
  if not exists (select 1 from public.chats c where c.id = new.chat_id and c.kind = 'direct') then return null; end if;
  select * into s from public.chat_streaks where chat_id = new.chat_id for update;
  if s.chat_id is null then
    select m.profile_id into v_other from public.chat_members m
     where m.chat_id = new.chat_id and m.profile_id <> new.sender_id limit 1;
    if v_other is null then return null; end if;
    insert into public.chat_streaks (chat_id, a_id, a_day, b_id) values (new.chat_id, new.sender_id, v_today, v_other)
      on conflict (chat_id) do nothing;
    return null;
  end if;
  if s.a_id = new.sender_id then
    if s.a_day is not distinct from v_today then return null; end if;   -- already counted today: nothing to do
    s.a_day := v_today;
  elsif s.b_id = new.sender_id then
    if s.b_day is not distinct from v_today then return null; end if;
    s.b_day := v_today;
  else
    return null;
  end if;
  if s.a_day = v_today and s.b_day = v_today and s.streak_day is distinct from v_today then
    s.days := case when s.streak_day = v_today - 1 then s.days + 1 else 1 end;
    s.streak_day := v_today;
    s.best := greatest(s.best, s.days);
  end if;
  update public.chat_streaks set a_day = s.a_day, b_day = s.b_day, days = s.days, streak_day = s.streak_day, best = s.best
   where chat_id = new.chat_id;
  return null;
end;
$$;
revoke execute on function public.messages_streak() from public, anon, authenticated;
drop trigger if exists messages_streak on public.messages;
create trigger messages_streak after insert on public.messages
  for each row execute function public.messages_streak();

-- Your live streaks (at least 2 days, and still alive: counted today or yesterday).
create or replace function public.my_streaks()
returns table (chat_id uuid, days int, best int, today_done boolean)
language sql stable security invoker set search_path = public as $$
  select s.chat_id, s.days, s.best, s.streak_day = (now() at time zone 'Asia/Dhaka')::date
    from public.chat_streaks s
   where (public.owns(s.a_id) or public.owns(s.b_id))
     and s.days >= 2
     and s.streak_day >= (now() at time zone 'Asia/Dhaka')::date - 1;
$$;
revoke execute on function public.my_streaks() from public, anon;
grant execute on function public.my_streaks() to authenticated;
