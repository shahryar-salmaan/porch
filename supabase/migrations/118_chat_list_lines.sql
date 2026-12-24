-- 118: the chats list says more about each chat's last message: who wrote it (in groups),
-- and "a sticker" instead of "a photo". Nothing else changes, and older apps ignore the new parts.
-- Safe to run again.
begin;
drop function if exists public.my_chats();
drop function if exists public.chat_inbox(boolean);
create or replace function public.chat_inbox(p_ignored boolean)
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint,
  muted_until timestamptz, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint, request_state text, last_seen boolean, last_gif boolean,
  last_sticker boolean, last_sender_name text
)
language sql stable security definer set search_path = public as $$
  select ch.id, ch.kind, ch.name, ch.avatar_url, ch.last_message_at,
         op.id, op.username, op.display_name, op.avatar_url, op.is_bot, op.verified,
         case when lm.expires_at is null then lm.body end, lm.sender_id, lm.image_url is not null,
         (select count(*) from public.messages x
           where x.chat_id = ch.id and x.id > mine.last_read_id and x.deleted_at is null
             and x.sender_id is distinct from mine.profile_id
             and (x.expires_at is null or x.expires_at > statement_timestamp())),
         (select count(*) from public.chat_members y where y.chat_id = ch.id),
         mine.muted_until, op.nickname, mine.cleared_id, case when lm.expires_at is null then lm.kind else 'temporary' end, lm.audio_url is not null, mine.last_read_id,
         mine.request_state, coalesce(lm.sender_id=mine.profile_id and op.last_read_id>=lm.id and op.request_state='open',false),
         coalesce(lm.image_url ~* '[.]gif$', false),
         coalesce(lm.image_url like '%/stickers/%', false),
         -- who wrote it, in groups only, and only for other people's messages
         case when ch.kind = 'group' and lm.sender_id is distinct from mine.profile_id and lm.kind is distinct from 'system'
              then (select coalesce(o.nickname, p.display_name) from public.profiles p
                      left join public.chat_members o on o.chat_id = ch.id and o.profile_id = p.id
                     where p.id = lm.sender_id) end
  from public.chat_members mine
  join public.chats ch on ch.id = mine.chat_id
  left join lateral (
    select p.*, o.nickname, o.last_read_id, o.request_state from public.chat_members o join public.profiles p on p.id = o.profile_id
    where ch.kind = 'direct' and o.chat_id = ch.id and o.profile_id <> mine.profile_id limit 1
  ) op on true
  left join lateral (
    select m.id, m.body, m.sender_id, m.image_url, m.audio_url, m.kind, m.expires_at from public.messages m
    where m.chat_id = ch.id and m.deleted_at is null and m.id > mine.cleared_id
      and (m.expires_at is null or m.expires_at > statement_timestamp()) order by m.id desc limit 1
  ) lm on true
  where mine.profile_id = public.me() and (p_ignored or not mine.hidden)
    and p_ignored = exists (
      select from public.ignored_chats i where i.chat_id = ch.id and i.profile_id = mine.profile_id
    )
  order by (mine.request_state='pending'),ch.last_message_at desc;
$$;
create function public.my_chats()
returns table (
  id uuid, kind text, name text, avatar_url text, last_message_at timestamptz,
  other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text,
  last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint,
  muted_until timestamptz, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint, request_state text, last_seen boolean, last_gif boolean,
  last_sticker boolean, last_sender_name text
)
language sql stable security definer set search_path = public as $$
  select * from public.chat_inbox(false);
$$;
revoke execute on function public.chat_inbox(boolean), public.my_chats() from public, anon;
grant execute on function public.chat_inbox(boolean), public.my_chats() to authenticated;
commit;
notify pgrst, 'reload schema';
