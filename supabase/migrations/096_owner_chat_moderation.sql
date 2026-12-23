-- 096: inside an investigation, the owner can also remove a message or a reaction and see the photos
-- and voice messages of that chat; and a list of who sends the most messages. Safe to run more than once.
--
-- The rules of the investigation tool stay (013, 032, 067): OWNER role only, a written reason, a code
-- from the last 10 minutes, and every look and change in the audit log. Never give any of this to
-- admins, moderators or support. Nothing here changes what a message says, or signs in as someone.
-- The person whose message or reaction is removed gets a notice.

-- What was removed, with its text. Only read through owner_removed_messages(): the audit log, which
-- admins can read too, never holds the words of a private message.
create table if not exists public.message_removals (
  message_id bigint primary key,
  chat_id    uuid not null,
  sender     uuid references public.profiles (id) on delete cascade,
  body       text not null default '',
  had_media  boolean not null default false,
  reason     text not null,
  removed_by uuid,
  removed_at timestamptz not null default now()
);
create index if not exists message_removals_sender_idx on public.message_removals (sender, removed_at desc);
alter table public.message_removals enable row level security;   -- and no policies: nobody reads it directly
revoke all on public.message_removals from public, anon, authenticated;

create or replace function public.owner_remove_message(p_message bigint, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare r public.messages; v_reason text := left(trim(coalesce(p_reason, '')), 500);
begin
  perform porch_private.require_owner_investigation(p_reason);
  select * into r from public.messages where id = p_message for update;
  if r.id is null or r.kind = 'system' then raise exception 'not_found'; end if;
  if r.deleted_at is not null then return; end if;
  insert into public.message_removals (message_id, chat_id, sender, body, had_media, reason, removed_by)
  values (r.id, r.chat_id, r.sender_id, coalesce(r.body, ''), r.image_url is not null or r.audio_url is not null, v_reason, auth.uid())
  on conflict (message_id) do nothing;
  update public.messages set deleted_at = now() where id = p_message;
  if r.sender_id is not null then perform public.removal_notice(r.sender_id, 'message', r.body, null); end if;
  perform public.audit('chat.message_removed', r.sender_id, jsonb_build_object('message_id', p_message, 'chat', r.chat_id, 'reason', v_reason));
end;
$$;

create or replace function public.owner_remove_reaction(p_message bigint, p_profile uuid, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare v_emoji text;
begin
  perform porch_private.require_owner_investigation(p_reason);
  delete from public.message_reactions where message_id = p_message and profile_id = p_profile returning emoji into v_emoji;
  if v_emoji is null then return; end if;
  perform public.give_notice(p_profile, 'message', 'We removed your reaction',
    'We removed a reaction you left on a chat message because it goes against the Porch rules.');
  perform public.audit('chat.reaction_removed', p_profile, jsonb_build_object('message_id', p_message, 'reason', left(trim(p_reason), 500)));
end;
$$;

create or replace function public.owner_investigate_reactions(p_chat uuid, p_reason text)
returns table (message_id bigint, profile_id uuid, username text, emoji text)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  perform porch_private.require_owner_investigation(p_reason);
  perform public.audit('chat.investigate_reactions', null, jsonb_build_object('chat', p_chat, 'reason', left(trim(p_reason), 500)));
  return query
    select x.message_id, x.profile_id, p.username, x.emoji
      from public.message_reactions x
      join public.messages m on m.id = x.message_id and m.chat_id = p_chat and m.deleted_at is null
      left join public.profiles p on p.id = x.profile_id
     order by x.message_id desc limit 1000;
end;
$$;

-- The photos and voice messages of one chat, newest first.
create or replace function public.owner_investigate_media(p_chat uuid, p_reason text, p_before bigint default null)
returns table (id bigint, sender_username text, sender_name text, photos text[], audio_url text, audio_ms bigint, created_at timestamptz)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  perform porch_private.require_owner_investigation(p_reason);
  perform public.audit('chat.investigate_media', null, jsonb_build_object('chat', p_chat, 'reason', left(trim(p_reason), 500), 'before', p_before));
  return query
    select x.id, p.username, p.display_name,
           case when x.image_url is null then '{}'::text[] else array[x.image_url] || x.additional_image_urls end,
           x.audio_url, x.audio_ms::bigint, x.created_at
      from public.messages x left join public.profiles p on p.id = x.sender_id
     where x.chat_id = p_chat and x.deleted_at is null and (x.image_url is not null or x.audio_url is not null)
       and (x.expires_at is null or x.expires_at > statement_timestamp())
       and (p_before is null or x.id < p_before)
     order by x.id desc limit 60;
end;
$$;

-- What Porch removed from this person's chats, with the reason.
create or replace function public.owner_removed_messages(p_profile uuid, p_reason text)
returns table (message_id bigint, chat_id uuid, body text, had_media boolean, reason text, removed_at timestamptz)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  perform porch_private.require_owner_investigation(p_reason);
  perform public.audit('chat.investigate_removed', p_profile, jsonb_build_object('reason', left(trim(p_reason), 500)));
  return query select r.message_id, r.chat_id, r.body, r.had_media, r.reason, r.removed_at
    from public.message_removals r where r.sender = p_profile order by r.removed_at desc limit 200;
end;
$$;

-- May the owner open this private chat file right now? Only while investigating that very chat:
-- they looked at it (with a reason and a code) in the last 10 minutes, and the file is still in it.
create or replace function public.owner_investigating_file(p_name text)
returns boolean language plpgsql stable security definer set search_path = public as $$
declare v_chat text := split_part(p_name, '/', 2);
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then return false; end if;
  begin
    perform porch_private.require_owner_investigation('opening a file in this chat');
  exception when others then return false;
  end;
  return exists (select 1 from public.audit_log l
                  where l.actor_id = auth.uid() and l.action in ('chat.investigate_read', 'chat.investigate_media')
                    and l.created_at > now() - interval '10 minutes' and l.details->>'chat' = v_chat)
     and exists (select 1 from public.messages m
                  where m.chat_id::text = v_chat and m.deleted_at is null
                    and (m.expires_at is null or m.expires_at > now())
                    and (m.image_url = 'chat-media/' || p_name or m.audio_url = 'chat-media/' || p_name
                      or m.additional_image_urls @> array['chat-media/' || p_name]));
end;
$$;
drop policy if exists "owner opens files of an investigated chat" on storage.objects;
create policy "owner opens files of an investigated chat" on storage.objects for select to authenticated
  using (bucket_id = 'chat-media' and public.owner_investigating_file(name));

-- Who sends the most messages: numbers only, never to whom or what. (Who one person writes to most
-- is in their investigation, with a reason.)
create or replace function public.owner_top_chatters(p_days int default 7)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, sent bigint, chats bigint)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, p.verified::text, t.sent, t.chats
      from (select m.sender_id, count(*) as sent, count(distinct m.chat_id) as chats
              from public.messages m
             where m.created_at > now() - make_interval(days => least(greatest(coalesce(p_days, 7), 1), 30)) and m.kind <> 'system'
             group by m.sender_id) t
      join public.profiles p on p.id = t.sender_id and not p.is_bot
     order by t.sent desc, p.username limit 20;
end;
$$;

revoke all on function public.owner_remove_message(bigint, text), public.owner_remove_reaction(bigint, uuid, text),
  public.owner_investigate_reactions(uuid, text), public.owner_investigate_media(uuid, text, bigint),
  public.owner_removed_messages(uuid, text), public.owner_investigating_file(text), public.owner_top_chatters(int) from public, anon;
grant execute on function public.owner_remove_message(bigint, text), public.owner_remove_reaction(bigint, uuid, text),
  public.owner_investigate_reactions(uuid, text), public.owner_investigate_media(uuid, text, bigint),
  public.owner_removed_messages(uuid, text), public.owner_investigating_file(text), public.owner_top_chatters(int) to authenticated;
