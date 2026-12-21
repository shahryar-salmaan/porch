-- Audio-only rooms for up to four people. Private chat contents and SDP are never published.
begin;
create table if not exists public.audio_calls (
  id uuid primary key default gen_random_uuid(),
  chat_id uuid not null references public.chats(id) on delete cascade,
  created_by uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default clock_timestamp(),
  expires_at timestamptz not null default (clock_timestamp() + interval '1 hour'),
  ended_at timestamptz
);
create table if not exists public.audio_call_members (
  call_id uuid not null references public.audio_calls(id) on delete cascade,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  invited_by uuid not null references public.profiles(id) on delete cascade,
  from_chat boolean not null,
  state text not null check (state in ('invited', 'joined', 'declined', 'left')),
  expires_at timestamptz not null,
  primary key (call_id, profile_id)
);
create table if not exists public.audio_call_pairs (
  call_id uuid not null references public.audio_calls(id) on delete cascade,
  offerer uuid not null,
  answerer uuid not null,
  offer text not null check (octet_length(offer) <= 16384),
  answer text check (octet_length(answer) <= 16384),
  check (offerer < answerer),
  foreign key (call_id, offerer) references public.audio_call_members(call_id, profile_id) on delete cascade,
  foreign key (call_id, answerer) references public.audio_call_members(call_id, profile_id) on delete cascade,
  primary key (call_id, offerer, answerer)
);
create index if not exists audio_calls_by_creator on public.audio_calls(created_by, created_at desc);
create index if not exists audio_calls_by_expiry on public.audio_calls(expires_at);
create index if not exists audio_call_members_by_profile on public.audio_call_members(profile_id, expires_at);
alter table public.audio_calls enable row level security;
alter table public.audio_call_members enable row level security;
alter table public.audio_call_pairs enable row level security;
revoke all on public.audio_calls, public.audio_call_members, public.audio_call_pairs from public, anon, authenticated;
grant select on public.audio_call_members to authenticated, service_role;
grant select on public.audio_calls to service_role;
drop policy if exists "see your audio invitations" on public.audio_call_members;
create policy "see your audio invitations" on public.audio_call_members for select to authenticated
using (profile_id = (select public.me()));

create or replace function public.audio_profile_available(p_profile uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select from public.profiles where id = p_profile and not is_bot and not is_page)
    and not public.owner_banned(p_profile) and not public.is_restricted(p_profile, 'messages');
$$;
create or replace function public.audio_chat_member(p_chat uuid, p_profile uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select from public.chat_members where chat_id = p_chat and profile_id = p_profile and request_state = 'open')
    and not exists (select from public.ignored_chats where chat_id = p_chat and profile_id = p_profile);
$$;
create or replace function public.audio_can_invite(p_chat uuid, p_sender uuid, p_target uuid, p_from_chat boolean)
returns boolean language sql stable security definer set search_path = public as $$
  select public.audio_profile_available(p_sender) and public.audio_profile_available(p_target)
    and public.can_reach(p_sender, p_target)
    and (case when p_from_chat then public.audio_chat_member(p_chat, p_sender) and public.audio_chat_member(p_chat, p_target)
              else public.are_friends(p_sender, p_target) end)
    and not exists (
      select from public.chats c join public.ignored_chats i on i.chat_id = c.id
      where c.direct_key = least(p_sender::text, p_target::text) || ':' || greatest(p_sender::text, p_target::text)
        and i.profile_id in (p_sender, p_target)
    );
$$;
revoke execute on function public.audio_profile_available(uuid), public.audio_chat_member(uuid, uuid),
  public.audio_can_invite(uuid, uuid, uuid, boolean) from public, anon, authenticated;

create or replace function public.start_audio_call(p_chat uuid, p_people uuid[])
returns uuid language plpgsql security definer set search_path = public as $$
declare
  viewer uuid := public.me();
  room_id uuid;
  kind text;
  size integer := coalesce(cardinality(p_people), 0);
begin
  select c.kind into kind from public.chats c where c.id = p_chat;
  if not public.audio_profile_available(viewer) or not public.audio_chat_member(p_chat, viewer)
    or size not between 1 and 3 or kind not in ('direct', 'group')
    or (kind = 'direct' and size <> 1)
    or size <> (select count(distinct person) from unnest(p_people) person)
    or exists (select from unnest(p_people) person where not public.audio_can_invite(p_chat, viewer, person, true))
    then raise exception 'call_unavailable'; end if;

  perform pg_advisory_xact_lock(hashtextextended('porch.audio:' || viewer::text, 0));
  if exists (select from public.audio_call_members m join public.audio_calls r on r.id = m.call_id
      where m.profile_id = viewer and m.state = 'joined' and m.expires_at > clock_timestamp()
        and r.ended_at is null and r.expires_at > clock_timestamp()) then raise exception 'call_busy'; end if;
  if (select count(*) from public.audio_calls where created_by = viewer
      and created_at > clock_timestamp() - interval '2 minutes') >= 5 then raise exception 'call_rate_limit'; end if;

  insert into public.audio_calls(chat_id, created_by) values (p_chat, viewer) returning id into room_id;
  insert into public.audio_call_members(call_id, profile_id, invited_by, from_chat, state, expires_at)
    values (room_id, viewer, viewer, true, 'joined', clock_timestamp() + interval '55 seconds');
  insert into public.audio_call_members(call_id, profile_id, invited_by, from_chat, state, expires_at)
    select room_id, person, viewer, true, 'invited', clock_timestamp() + interval '45 seconds'
    from unnest(p_people) person;
  return room_id;
end;
$$;
revoke execute on function public.start_audio_call(uuid, uuid[]) from public, anon;
grant execute on function public.start_audio_call(uuid, uuid[]) to authenticated;

-- A guest joins only the call, and gains no rights on its originating chat.
create or replace function public.invite_audio_friend(p_call uuid, p_friend uuid)
returns void language plpgsql security definer set search_path = public as $$
declare viewer uuid := public.me(); room public.audio_calls%rowtype;
begin
  select * into room from public.audio_calls where id = p_call for update;
  if room.id is null or room.ended_at is not null or room.expires_at <= clock_timestamp()
    or not exists (select from public.audio_call_members where call_id = p_call and profile_id = viewer
                   and state = 'joined' and expires_at > clock_timestamp()
                   and (not from_chat or public.audio_chat_member(room.chat_id, viewer)))
    or not public.audio_can_invite(room.chat_id, viewer, p_friend, false)
    or exists (select from public.audio_call_members where call_id = p_call and state = 'joined'
               and expires_at > clock_timestamp() and public.blocked_either(profile_id, p_friend))
    then raise exception 'call_unavailable'; end if;
  if (select count(*) from public.audio_call_members where call_id = p_call) >= 12 then
    raise exception 'call_rate_limit';
  end if;
  if exists (select from public.audio_call_members where call_id = p_call and profile_id = p_friend) then
    raise exception 'call_already_invited';
  end if;
  if (select count(*) from public.audio_call_members where call_id = p_call
      and state in ('invited', 'joined') and expires_at > clock_timestamp()) >= 4 then raise exception 'call_full'; end if;
  insert into public.audio_call_members(call_id, profile_id, invited_by, from_chat, state, expires_at)
    values (p_call, p_friend, viewer, false, 'invited', clock_timestamp() + interval '45 seconds');
end;
$$;
revoke execute on function public.invite_audio_friend(uuid, uuid) from public, anon;
grant execute on function public.invite_audio_friend(uuid, uuid) to authenticated;

create or replace function public.audio_call_action(p_call uuid, p_action text, p_peer uuid default null, p_description text default null)
returns void language plpgsql security definer set search_path = public as $$
declare
  viewer uuid := public.me();
  room public.audio_calls%rowtype;
  mine public.audio_call_members%rowtype;
begin
  select * into room from public.audio_calls where id = p_call for update;
  select * into mine from public.audio_call_members where call_id = p_call and profile_id = viewer;
  if not found then raise exception 'call_unavailable'; end if;

  if p_action in ('leave', 'decline') then
    update public.audio_call_members set state = case when state = 'invited' then 'declined' else 'left' end,
      expires_at = clock_timestamp() where call_id = p_call and profile_id = viewer
        and state in ('invited', 'joined') and (p_action <> 'decline' or state = 'invited');
    delete from public.audio_call_pairs where call_id = p_call and viewer in (offerer, answerer);
    if not exists (select from public.audio_call_members where call_id = p_call and state = 'joined' and expires_at > clock_timestamp()) then
      update public.audio_calls set ended_at = clock_timestamp() where id = p_call and ended_at is null;
      delete from public.audio_call_pairs where call_id = p_call;
    end if;
    return;
  end if;

  if room.ended_at is not null or room.expires_at <= clock_timestamp() or mine.expires_at <= clock_timestamp()
    or not public.audio_profile_available(viewer)
    or (mine.from_chat and not public.audio_chat_member(room.chat_id, viewer))
    or exists (select from public.audio_call_members where call_id = p_call and state = 'joined'
               and expires_at > clock_timestamp() and public.blocked_either(profile_id, viewer))
    then raise exception 'call_unavailable'; end if;

  if p_action = 'accept' and mine.state = 'invited' then
    if not public.audio_can_invite(room.chat_id, mine.invited_by, viewer, mine.from_chat)
      or not exists (select from public.audio_call_members where call_id = p_call
                     and state = 'joined' and expires_at > clock_timestamp()) then raise exception 'call_unavailable'; end if;
    perform pg_advisory_xact_lock(hashtextextended('porch.audio:' || viewer::text, 0));
    if exists (select from public.audio_call_members m join public.audio_calls r on r.id = m.call_id
        where m.profile_id = viewer and m.state = 'joined' and m.expires_at > clock_timestamp()
          and r.ended_at is null and r.expires_at > clock_timestamp()) then raise exception 'call_busy'; end if;
    update public.audio_call_members set state = 'joined',
      expires_at = least(room.expires_at, clock_timestamp() + interval '55 seconds')
      where call_id = p_call and profile_id = viewer;
  elsif p_action = 'heartbeat' and mine.state = 'joined' then
    update public.audio_call_members set expires_at = least(room.expires_at, clock_timestamp() + interval '55 seconds')
      where call_id = p_call and profile_id = viewer;
  elsif mine.state = 'joined' and p_action in ('offer', 'answer') then
    if p_description is null or octet_length(p_description) > 16384 or left(p_description, 3) <> 'v=0'
      or (select count(*) from regexp_split_to_table(p_description, E'\r?\n') line where line like 'm=%') <> 1
      or not exists (select from regexp_split_to_table(p_description, E'\r?\n') line
        where line ~ '^m=audio[[:blank:]]+[1-9][0-9]*[[:blank:]]+(UDP/TLS/RTP/SAVPF|RTP/SAVPF)[[:blank:]]')
      or p_peer is null or p_peer = viewer
      or (p_action = 'offer' and viewer > p_peer) or (p_action = 'answer' and viewer < p_peer)
      or not exists (select from public.audio_call_members m where m.call_id = p_call and m.profile_id = p_peer
        and m.state = 'joined' and m.expires_at > clock_timestamp() and public.audio_profile_available(p_peer)
        and (not m.from_chat or public.audio_chat_member(room.chat_id, p_peer)))
      then raise exception 'call_unavailable'; end if;
    if p_action = 'offer' then
      insert into public.audio_call_pairs(call_id, offerer, answerer, offer)
        values (p_call, viewer, p_peer, p_description) on conflict do nothing;
    else
      update public.audio_call_pairs set answer = p_description
        where call_id = p_call and offerer = p_peer and answerer = viewer and answer is null;
      if not found and not exists (select from public.audio_call_pairs
          where call_id = p_call and offerer = p_peer and answerer = viewer and answer = p_description)
        then raise exception 'call_unavailable'; end if;
    end if;
  else raise exception 'call_unavailable';
  end if;
end;
$$;
revoke execute on function public.audio_call_action(uuid, text, uuid, text) from public, anon;
grant execute on function public.audio_call_action(uuid, text, uuid, text) to authenticated;

create or replace function public.audio_call_state(p_call uuid, p_descriptions boolean default false)
returns jsonb language sql stable security definer set search_path = public as $$
  with viewable as (
    select m.*, r.chat_id, r.expires_at as room_expiry,
      r.ended_at is null and r.expires_at > statement_timestamp() and m.expires_at > statement_timestamp()
      and public.audio_profile_available(m.profile_id)
      and (not m.from_chat or public.audio_chat_member(r.chat_id, m.profile_id))
      and not exists (select from public.audio_call_members other where other.call_id = p_call
        and other.state = 'joined' and other.expires_at > statement_timestamp()
        and public.blocked_either(other.profile_id, m.profile_id))
      and (m.state <> 'invited' or (public.audio_can_invite(r.chat_id, m.invited_by, m.profile_id, m.from_chat)
        and exists (select from public.audio_call_members joined where joined.call_id = r.id
          and joined.state = 'joined' and joined.expires_at > statement_timestamp())))
      as live
    from public.audio_call_members m join public.audio_calls r on r.id = m.call_id
    where m.call_id = p_call and m.profile_id = public.me()
  )
  select jsonb_build_object('id', m.call_id, 'profile_id', m.profile_id, 'room_expires_at', m.room_expiry,
    'state', case when m.live and m.state in ('joined', 'invited') then m.state else 'ended' end,
    'ttl_ms', greatest(0, extract(epoch from (least(m.expires_at, m.room_expiry) - statement_timestamp())) * 1000)::bigint,
    'inviter', case when m.live and m.state = 'invited' then (select display_name from public.profiles where id = m.invited_by) end,
    'peers', coalesce((select jsonb_agg(jsonb_build_object('id', other.profile_id, 'name', p.display_name,
        'state', other.state, 'offerer', m.profile_id < other.profile_id,
        'description', case when p_descriptions then
          case when m.profile_id < other.profile_id then d.answer else d.offer end end)
        order by p.display_name, other.profile_id)
      from public.audio_call_members other join public.profiles p on p.id = other.profile_id
      left join public.audio_call_pairs d on p_descriptions and d.call_id = m.call_id
        and d.offerer = least(m.profile_id, other.profile_id) and d.answerer = greatest(m.profile_id, other.profile_id)
      where m.live and m.state = 'joined' and other.call_id = m.call_id and other.profile_id <> m.profile_id
        and other.state in ('invited', 'joined') and other.expires_at > statement_timestamp()
        and public.audio_profile_available(other.profile_id)
        and (not other.from_chat or public.audio_chat_member(m.chat_id, other.profile_id))), '[]'::jsonb))
  from viewable m;
$$;
revoke execute on function public.audio_call_state(uuid, boolean) from public, anon;
grant execute on function public.audio_call_state(uuid, boolean) to authenticated;

create or replace function public.incoming_audio_call()
returns uuid language sql stable security definer set search_path = public as $$
  select m.call_id
  from public.audio_call_members m join public.audio_calls r on r.id = m.call_id
  where m.profile_id = public.me() and m.state = 'invited' and m.expires_at > statement_timestamp()
    and r.ended_at is null and r.expires_at > statement_timestamp()
    and public.audio_can_invite(r.chat_id, m.invited_by, m.profile_id, m.from_chat)
    and exists (select from public.audio_call_members joined where joined.call_id = r.id
      and joined.state = 'joined' and joined.expires_at > statement_timestamp())
  order by m.expires_at desc limit 1;
$$;
revoke execute on function public.incoming_audio_call() from public, anon;
grant execute on function public.incoming_audio_call() to authenticated;

create or replace function public.clean_up_audio_calls()
returns void language sql set search_path = public as $$
  delete from public.audio_call_pairs pair using public.audio_calls r
    where r.id = pair.call_id and (r.ended_at is not null or r.expires_at <= statement_timestamp()
      or exists (select from public.audio_call_members m where m.call_id = r.id
        and m.profile_id in (pair.offerer, pair.answerer) and m.expires_at <= statement_timestamp()));
  delete from public.audio_calls where created_at < statement_timestamp() - interval '1 day';
$$;
revoke execute on function public.clean_up_audio_calls() from public, anon, authenticated;
do $$
begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-clean-up-audio-calls', '* * * * *', 'select public.clean_up_audio_calls()');
  end if;
end;
$$;
commit;
