-- Ignore is private to the active profile. It is independent of mute and clear history.
begin;

create table if not exists public.ignored_chats (
  profile_id uuid not null,
  chat_id uuid not null,
  primary key (profile_id, chat_id),
  foreign key (chat_id, profile_id) references public.chat_members(chat_id, profile_id) on delete cascade
);
alter table public.ignored_chats enable row level security;
revoke all on public.ignored_chats from public, anon, authenticated;
grant select on public.ignored_chats to authenticated, service_role;
drop policy if exists "see your ignored chats" on public.ignored_chats;
create policy "see your ignored chats" on public.ignored_chats for select to authenticated
using (profile_id = (select public.me()));

create or replace function public.set_chat_ignored(p_chat uuid, p_ignored boolean)
returns void language plpgsql security definer set search_path = public as $$
declare
  viewer uuid := public.me();
begin
  if p_ignored is null or not public.in_chat(p_chat) or public.is_banned() then
    raise exception 'not_allowed';
  end if;
  if p_ignored then
    if not exists (select from public.chat_members where chat_id = p_chat and profile_id = viewer and request_state = 'open')
      or exists (select from public.chat_members where chat_id = p_chat and request_state <> 'open') then
      raise exception 'request_pending';
    end if;
    insert into public.ignored_chats(profile_id, chat_id) values (viewer, p_chat) on conflict do nothing;
  else
    delete from public.ignored_chats where profile_id = viewer and chat_id = p_chat;
  end if;
end;
$$;
revoke execute on function public.set_chat_ignored(uuid, boolean) from public, anon;
grant execute on function public.set_chat_ignored(uuid, boolean) to authenticated;

-- (dropped first: update 118 gives these more columns, and this file must stay safe to run again)
drop function if exists public.my_chats();
drop function if exists public.chat_inbox(boolean);
create or replace function public.chat_inbox(p_ignored boolean)
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint,
  muted_until timestamptz, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint, request_state text, last_seen boolean, last_gif boolean
)
language sql stable security definer set search_path = public as $$
  select ch.id, ch.kind, ch.name, ch.avatar_url, ch.last_message_at,
         op.id, op.username, op.display_name, op.avatar_url, op.is_bot, op.verified,
         lm.body, lm.sender_id, lm.image_url is not null,
         (select count(*) from public.messages x
           where x.chat_id = ch.id and x.id > mine.last_read_id and x.sender_id is distinct from mine.profile_id),
         (select count(*) from public.chat_members y where y.chat_id = ch.id),
         mine.muted_until, op.nickname, mine.cleared_id, lm.kind, lm.audio_url is not null, mine.last_read_id,
         mine.request_state, coalesce(lm.sender_id=mine.profile_id and op.last_read_id>=lm.id and op.request_state='open',false),
         coalesce(lm.image_url ~* '[.]gif$', false)
  from public.chat_members mine
  join public.chats ch on ch.id = mine.chat_id
  left join lateral (
    select p.*, o.nickname, o.last_read_id, o.request_state from public.chat_members o join public.profiles p on p.id = o.profile_id
    where ch.kind = 'direct' and o.chat_id = ch.id and o.profile_id <> mine.profile_id limit 1
  ) op on true
  left join lateral (
    select m.id, m.body, m.sender_id, m.image_url, m.audio_url, m.kind from public.messages m
    where m.chat_id = ch.id and m.deleted_at is null and m.id > mine.cleared_id order by m.id desc limit 1
  ) lm on true
  where mine.profile_id = public.me() and (p_ignored or not mine.hidden)
    and p_ignored = exists (
      select from public.ignored_chats i where i.chat_id = ch.id and i.profile_id = mine.profile_id
    )
  order by (mine.request_state='pending'),ch.last_message_at desc;
$$;

-- Keep the existing inbox RPC compatible with installed clients.
create or replace function public.my_chats()
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint,
  muted_until timestamptz, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint, request_state text, last_seen boolean, last_gif boolean
)
language sql stable security definer set search_path = public as $$
  select * from public.chat_inbox(false);
$$;
revoke execute on function public.chat_inbox(boolean), public.my_chats() from public, anon;
grant execute on function public.chat_inbox(boolean), public.my_chats() to authenticated;

create or replace function public.skip_ignored_chat_notification()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.chat_id is not null and new.kind in ('mention', 'message_reaction')
    and exists (select from public.ignored_chats where chat_id = new.chat_id and profile_id = new.user_id) then
    return null;
  end if;
  return new;
end;
$$;
revoke execute on function public.skip_ignored_chat_notification() from public, anon;
grant execute on function public.skip_ignored_chat_notification() to authenticated;
drop trigger if exists skip_ignored_chat_notification on public.notifications;
create trigger skip_ignored_chat_notification before insert on public.notifications
for each row execute function public.skip_ignored_chat_notification();

commit;
