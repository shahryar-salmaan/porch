-- 128: several pinned messages in a chat, taking back a declined message request, photos in comments.
-- Safe to run more than once.
begin;
set local lock_timeout = '5s';

-- ------------------------------------------------------------------ 1. several pinned messages
-- One row per pinned message instead of one per chat; the ones pinned now stay. Who can see them is unchanged (048).
alter table public.message_pins add column if not exists pinned_at timestamptz not null default now();
do $$
begin
  if (select array_length(conkey, 1) from pg_constraint where conrelid = 'public.message_pins'::regclass and contype = 'p') = 1 then
    alter table public.message_pins drop constraint message_pins_pkey;
    alter table public.message_pins add primary key (chat_id, message_id);
  end if;
end $$;

create or replace function public.set_pin(p_kind text, p_id bigint, p_pin boolean)
returns void language plpgsql security definer set search_path = public as $$
declare
  viewer uuid := public.me();
  parent bigint;
  room uuid;
begin
  if viewer is null or public.is_banned() or p_pin is null then raise exception 'not_allowed'; end if;
  if p_kind = 'post' then
    if not exists (select from public.posts where id = p_id and author_id = viewer
          and community_id is null and not hidden_from_profile) then raise exception 'not_allowed'; end if;
    if p_pin then
      insert into public.profile_pins values (viewer,p_id)
        on conflict(profile_id) do update set post_id = excluded.post_id;
    else
      delete from public.profile_pins where profile_id = viewer and post_id = p_id;
    end if;
  elsif p_kind = 'comment' then
    select c.post_id into parent from public.comments c join public.posts p on p.id = c.post_id
      where c.id = p_id and p.author_id = viewer and c.reply_to is null
        and not public.blocked_either(viewer,c.author_id);
    if parent is null then raise exception 'not_allowed'; end if;
    if p_pin then
      insert into public.comment_pins values (parent,p_id)
        on conflict(post_id) do update set comment_id = excluded.comment_id;
    else
      delete from public.comment_pins where post_id = parent and comment_id = p_id;
    end if;
  elsif p_kind = 'message' then
    select m.chat_id into room from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id
      join public.chats ch on ch.id = m.chat_id
      where m.id = p_id and cm.profile_id = viewer and m.id > coalesce(cm.cleared_id,0)
        and m.kind <> 'system' and m.deleted_at is null and m.expires_at is null
        and (ch.kind = 'direct' or public.is_group_admin(ch.id));
    if room is null or not public.can_send(room,viewer)
       or exists (select from public.chat_members where chat_id = room and request_state <> 'open')
      then raise exception 'not_allowed'; end if;
    if p_pin then
      -- two people pinning at once wait for each other, so the limit holds
      perform pg_advisory_xact_lock(hashtextextended('message_pins:' || room::text, 0));
      -- deleted messages show nowhere, so they don't take up a place
      delete from public.message_pins mp using public.messages m
        where mp.chat_id = room and m.id = mp.message_id and m.deleted_at is not null;
      if not exists (select from public.message_pins where chat_id = room and message_id = p_id)
         and (select count(*) from public.message_pins where chat_id = room) >= 50
        then raise exception 'too_many_pinned_messages'; end if;
      insert into public.message_pins (chat_id, message_id) values (room,p_id) on conflict (chat_id, message_id) do nothing;
    else
      delete from public.message_pins where chat_id = room and message_id = p_id;
    end if;
  else raise exception 'not_allowed';
  end if;
end $$;
revoke all on function public.set_pin(text,bigint,boolean) from public, anon;
grant execute on function public.set_pin(text,bigint,boolean) to authenticated;

-- ------------------------------------------------------------------ 2. a declined request isn't the end
-- Accept works on a request you declined too, however long ago. Only the person who was asked can do it.
create or replace function public.answer_chat_request(p_chat uuid,p_accept boolean)
returns void language plpgsql security definer set search_path=public as $$
begin
 if public.is_banned() or p_accept is null then raise exception 'not_allowed'; end if;
 update public.chat_members set request_state=case when p_accept then 'open' else 'declined' end,
   hidden=not p_accept
 where chat_id=p_chat and profile_id=public.me()
   and (request_state='pending' or (p_accept and request_state='declined'));
 if not found then raise exception 'not_allowed'; end if;
end;
$$;
revoke all on function public.answer_chat_request(uuid,boolean) from public, anon;
grant execute on function public.answer_chat_request(uuid,boolean) to authenticated;

-- "Undo" right after declining: it waits in your requests again. The other person is told nothing.
create or replace function public.undo_decline_request(p_chat uuid)
returns void language plpgsql security definer set search_path=public as $$
begin
 if public.is_banned() then raise exception 'not_allowed'; end if;
 update public.chat_members set request_state='pending', hidden=false
 where chat_id=p_chat and profile_id=public.me() and request_state='declined';
 if not found then raise exception 'not_allowed'; end if;
end;
$$;
revoke all on function public.undo_decline_request(uuid) from public, anon;
grant execute on function public.undo_decline_request(uuid) to authenticated;

-- The requests you declined, newest first. Yours only. (my_chats leaves them out: they are hidden chats.)
create or replace function public.declined_requests()
returns table (id uuid, other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean,
               other_verified text, last_message_at timestamptz)
language sql stable security definer set search_path = public as $$
  select ch.id, p.id, p.username, p.display_name, p.avatar_url, p.is_bot, p.verified, ch.last_message_at
    from public.chat_members mine
    join public.chats ch on ch.id = mine.chat_id and ch.kind = 'direct'
    join public.chat_members o on o.chat_id = ch.id and o.profile_id <> mine.profile_id
    join public.profiles p on p.id = o.profile_id
   where mine.profile_id = public.me() and mine.request_state = 'declined'
     and not public.blocked_either(mine.profile_id, p.id)
   order by ch.last_message_at desc nulls last limit 100;
$$;
revoke all on function public.declined_requests() from public, anon;
grant execute on function public.declined_requests() to authenticated;

-- ------------------------------------------------------------------ 3. a photo in a comment
alter table public.comments add column if not exists image_url text;
-- the words may be left out when there is a photo
alter table public.comments drop constraint if exists comments_body_check;
alter table public.comments add constraint comments_body_check
  check (char_length(body) <= 500 and (char_length(trim(body)) >= 1 or image_url is not null));
-- only a picture from the writer's own photo folder: never an address somewhere else, never someone else's file
alter table public.comments drop constraint if exists comments_image_url_check;
alter table public.comments add constraint comments_image_url_check
  check (image_url ~ ('^https://[a-z0-9-]+[.]supabase[.]co/storage/v1/object/public/photos/' || author_id::text || '/[A-Za-z0-9_-]+[.](jpg|png|webp|gif)$'));

-- An edit changes the words only: the photo stays as it was (it can't be swapped after people reacted).
create or replace function public.comments_edit_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  new.post_id := old.post_id;
  new.author_id := old.author_id;
  new.created_at := old.created_at;
  new.image_url := old.image_url;
  if new.body is distinct from old.body then new.edited_at := now(); else new.edited_at := old.edited_at; end if;
  return new;
end;
$$;
revoke execute on function public.comments_edit_guard() from public, anon, authenticated;
-- A reported comment keeps its photo in the report, like a post does, so staff see what was reported.
create or replace function public.reports_before_insert()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if num_nonnulls(new.post_id, new.message_id, new.comment_id, new.profile_id) <> 1 then
    raise exception 'report one post, comment, message or profile';
  end if;
  if new.post_id is not null then
    select body, image_url, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.posts where id = new.post_id;
  elsif new.comment_id is not null then
    select body, image_url, author_id into new.reported_body, new.reported_image, new.reported_author
      from public.comments where id = new.comment_id;
  elsif new.message_id is not null then
    select body, image_url, sender_id into new.reported_body, new.reported_image, new.reported_author
      from public.messages where id = new.message_id;
  else
    select display_name || ' (@' || username || ')' || coalesce(': ' || nullif(bio, ''), ''), avatar_url, id
      into new.reported_body, new.reported_image, new.reported_author
      from public.profiles where id = new.profile_id;
  end if;
  new.resolved := false;
  new.resolved_by := null;
  new.resolved_at := null;
  new.resolution := null;
  return new;
end;
$$;
revoke all on function public.reports_before_insert() from public, anon, authenticated;
commit;
-- Polls in one-to-one chats too (they were for groups only, 107). You both see who picked what.
create or replace function public.messages_poll_guard()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_options text[];
begin
  if tg_op = 'UPDATE' then
    if new.deleted_at is not null then new.poll := null;   -- a deleted poll takes its votes with it
    elsif old.poll is not null and new.body is distinct from old.body then raise exception 'poll_no_edit'; end if;
    return new;
  end if;
  if new.poll is null then return new; end if;
  if new.kind <> 'text' or new.image_url is not null or new.audio_url is not null then raise exception 'poll_bad'; end if;
  if jsonb_typeof(new.poll) <> 'object' or jsonb_typeof(new.poll->'options') is distinct from 'array'
     or jsonb_array_length(new.poll->'options') > 10 or char_length(new.body) > 310 then raise exception 'poll_bad'; end if;
  select array_agg(trim(x) order by n) into v_options
    from jsonb_array_elements_text(new.poll->'options') with ordinality o(x, n) where trim(coalesce(x, '')) <> '';
  if coalesce(cardinality(v_options), 0) < 2 or exists (select 1 from unnest(v_options) x where char_length(x) > 80)
     or (select count(distinct lower(x)) from unnest(v_options) x) < cardinality(v_options) then raise exception 'poll_bad'; end if;
  -- only the choices are the sender's: a new poll never comes with votes in it
  new.poll := jsonb_build_object('options', to_jsonb(v_options), 'multi', coalesce(new.poll->'multi' = 'true'::jsonb, false), 'ended', false, 'votes', '{}'::jsonb);
  return new;
end;
$$;
revoke all on function public.messages_poll_guard() from public, anon, authenticated;

notify pgrst, 'reload schema';
