-- Existing threads stay open. Only new direct chats from non-friends start as requests.
alter table public.profiles drop constraint if exists profiles_message_privacy_check;
alter table public.profiles add constraint profiles_message_privacy_check
 check(message_privacy in ('everyone','friends','nobody'));
alter table public.chat_members add column if not exists request_state text not null default 'open'
 check(request_state in ('open','pending','declined'));

create or replace function public.can_reach(a uuid,b uuid)
returns boolean language sql stable security definer set search_path=public as $$
 select a<>b and not public.blocked_either(a,b) and exists(
   select from public.profiles where id=b and message_privacy<>'nobody'
   and (is_bot or message_privacy='everyone' or public.are_friends(a,b)));
$$;
create or replace function public.start_direct_chat(p_other uuid)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_me  uuid := public.me();
  v_key text;
  v_id  uuid;
begin
  if public.is_banned() then raise exception 'banned'; end if;
  v_key := least(v_me::text, p_other::text) || ':' || greatest(v_me::text, p_other::text);
  select id into v_id from public.chats where direct_key = v_key;
  if v_id is not null then
    update public.chat_members set hidden = false where chat_id = v_id and profile_id = v_me;
    return v_id;
  end if;
  if not public.can_reach(v_me, p_other) then
    raise exception 'not_allowed';
  end if;
  insert into public.chats (kind, direct_key, created_by) values ('direct', v_key, v_me) returning id into v_id;
  insert into public.chat_members (chat_id, profile_id) values (v_id, v_me), (v_id, p_other);
  if not public.are_friends(v_me,p_other) and not exists (
    select from public.profiles where id in (p_other,v_me) and is_bot
  ) then
    update public.chat_members set request_state='pending', hidden=true
      where chat_id=v_id and profile_id=p_other;
  end if;
  return v_id;
end;
$$;

-- Serialize competing first sends, including sends from older clients.
create or replace function public.guard_chat_request()
returns trigger language plpgsql security definer set search_path=public as $$
declare target uuid; state text;
begin
 if not exists(select from public.chats where id=new.chat_id and kind='direct') then return new; end if;
 select cm.profile_id,cm.request_state into target,state from public.chat_members cm
   where cm.chat_id=new.chat_id and cm.request_state<>'open' for update;
 if not found then return new; end if;
 if state='declined' or new.sender_id=target or not public.can_reach(new.sender_id,target) or
   exists(select from public.messages where chat_id=new.chat_id) then raise exception 'request_pending'; end if;
 return new;
end;
$$;
drop trigger if exists guard_chat_request on public.messages;
create trigger guard_chat_request before insert on public.messages for each row execute function public.guard_chat_request();

create or replace function public.answer_chat_request(p_chat uuid,p_accept boolean)
returns void language plpgsql security definer set search_path=public as $$
begin
 if public.is_banned() or p_accept is null then raise exception 'not_allowed'; end if;
 update public.chat_members set request_state=case when p_accept then 'open' else 'declined' end,
   hidden=not p_accept
 where chat_id=p_chat and profile_id=public.me() and request_state='pending';
 if not found then raise exception 'not_allowed'; end if;
end;
$$;
drop function if exists public.my_chats();
create function public.my_chats()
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
  where mine.profile_id = public.me() and not mine.hidden
  order by (mine.request_state='pending'),ch.last_message_at desc;
$$;
revoke execute on function public.can_reach(uuid,uuid), public.start_direct_chat(uuid), public.my_chats(),
 public.guard_chat_request(),public.answer_chat_request(uuid,boolean) from public,anon;
grant execute on function public.can_reach(uuid,uuid), public.start_direct_chat(uuid), public.my_chats(),
 public.guard_chat_request(),public.answer_chat_request(uuid,boolean) to authenticated;

-- Idempotent outbox retries, including after a lost HTTP response.
alter table public.messages add column if not exists client_id uuid;
create unique index if not exists message_retry_key on public.messages(sender_id,chat_id,client_id)
 where client_id is not null;
