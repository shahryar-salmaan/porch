-- 013: the owner can look into a person's chats during an investigation.
--
-- Only the OWNER role, never admins, moderators or support, and never through
-- the normal tables (their rules are unchanged). Each look needs a written
-- reason and is written to the audit log with that reason, so every access
-- can be checked later. The Terms of Service tell people this can happen.
-- Safe to run more than once.

-- A person's chats: who is in them and how many messages (no message text).
create or replace function public.owner_investigate_chats(p_profile uuid, p_reason text)
returns table (chat_id uuid, kind text, name text, members text, message_count bigint, last_message_at timestamptz)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_reason, ''))) < 10 then raise exception 'reason_required'; end if;
  -- Use signed authentication claims. Refreshing a token does not refresh the MFA time.
  if (auth.jwt()->>'aal') is distinct from 'aal2' or not exists (
    select from jsonb_array_elements(auth.jwt()->'amr') factor
    where factor->>'method' in ('totp','mfa/totp')
      and to_timestamp((factor->>'timestamp')::double precision)
          between now()-interval '10 minutes' and now()+interval '30 seconds'
  ) then raise exception 'recent_verification_required'; end if;
  perform public.audit('chat.investigate_list', p_profile, jsonb_build_object('reason', left(trim(p_reason), 500)));
  return query
    select c.id, c.kind, c.name,
           (select string_agg('@' || p.username, ', ' order by p.username)
              from public.chat_members m join public.profiles p on p.id = m.profile_id
             where m.chat_id = c.id),
           (select count(*) from public.messages x where x.chat_id = c.id),
           c.last_message_at
      from public.chats c
     where exists (select 1 from public.chat_members m where m.chat_id = c.id and m.profile_id = p_profile)
     order by c.last_message_at desc
     limit 200;
end;
$$;

-- The messages of one chat, newest first.
create or replace function public.owner_investigate_messages(p_chat uuid, p_reason text, p_before bigint default null, p_limit int default 100)
returns table (id bigint, sender_username text, sender_name text, body text, image_url text, audio_url text,
               created_at timestamptz, edited_at timestamptz, deleted_at timestamptz)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_reason, ''))) < 10 then raise exception 'reason_required'; end if;
  -- Use signed authentication claims. Refreshing a token does not refresh the MFA time.
  if (auth.jwt()->>'aal') is distinct from 'aal2' or not exists (
    select from jsonb_array_elements(auth.jwt()->'amr') factor
    where factor->>'method' in ('totp','mfa/totp')
      and to_timestamp((factor->>'timestamp')::double precision)
          between now()-interval '10 minutes' and now()+interval '30 seconds'
  ) then raise exception 'recent_verification_required'; end if;
  perform public.audit('chat.investigate_read', null,
    jsonb_build_object('chat', p_chat, 'reason', left(trim(p_reason), 500), 'before', p_before));
  return query
    select x.id, p.username, p.display_name, x.body, x.image_url, x.audio_url, x.created_at, x.edited_at, x.deleted_at
      from public.messages x left join public.profiles p on p.id = x.sender_id
     where x.chat_id = p_chat and (p_before is null or x.id < p_before)
     order by x.id desc
     limit least(greatest(coalesce(p_limit, 100), 1), 200);
end;
$$;

revoke execute on function public.owner_investigate_chats(uuid, text), public.owner_investigate_messages(uuid, text, bigint, int) from public, anon;
grant execute on function public.owner_investigate_chats(uuid, text), public.owner_investigate_messages(uuid, text, bigint, int) to authenticated;

-- Keep profile identity consistent for reads, sends and delivery markers.
create or replace function public.in_chat(c uuid)
returns boolean language sql stable security definer set search_path=public as $$
  select exists(select from public.chat_members where chat_id=c and profile_id=public.me());
$$;
drop policy if exists "send as active profile" on public.messages;
create policy "send as active profile" on public.messages as restrictive for insert to authenticated
  with check(sender_id=public.me());
drop policy if exists "edit as active profile" on public.messages;
create policy "edit as active profile" on public.messages as restrictive for update to authenticated
  using(sender_id=public.me()) with check(sender_id=public.me());
drop policy if exists "read marker for active profile" on public.chat_members;
create policy "read marker for active profile" on public.chat_members as restrictive for update to authenticated
  using(profile_id=public.me()) with check(profile_id=public.me());
create or replace function public.mark_delivered()
returns void language sql security definer set search_path=public as $$
 update public.chat_members cm set last_delivered_id=x.last_id from (
   select c.chat_id,(select max(m.id) from public.messages m where m.chat_id=c.chat_id) last_id
   from public.chat_members c where c.profile_id=public.me() and c.request_state='open'
 ) x where cm.chat_id=x.chat_id and cm.profile_id=public.me() and cm.last_delivered_id<x.last_id;
$$;
revoke execute on function public.in_chat(uuid),public.mark_delivered() from public,anon;
grant execute on function public.in_chat(uuid),public.mark_delivered() to authenticated;
