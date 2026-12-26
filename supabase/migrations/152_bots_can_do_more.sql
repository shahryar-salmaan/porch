-- 152: bots can take part: they hear when somebody calls them in a post or a comment, answers them or reacts,
-- and can reply, comment, react, send photos and polls, show the typing dots and help run a group.
--
-- What stays as it was: a bot never starts a chat, never sees a chat it isn't in or anything from before it was
-- added, and needs an admin's yes to post on its own or to read the feed. Everything goes through functions that
-- take the bot's secret key; nobody can call them without one. Bots never hear other bots, so two of them can't
-- talk to each other for ever.
--
-- Cheap on purpose: a bot is told "there is something new" over a live channel only it knows (no words in it) and
-- then asks once, instead of asking every few seconds. Bots that aren't running cost nothing.
begin;

-- ------------------------------------------------------------------ what happened (everything but messages)
create table if not exists porch_private.bot_events (
  id bigint generated always as identity primary key,
  bot uuid not null references public.bots(profile_id) on delete cascade,
  kind text not null check (kind in ('mention', 'reply', 'comment', 'reaction', 'join', 'leave', 'added')),
  person uuid references public.profiles(id) on delete cascade,
  chat_id uuid references public.chats(id) on delete cascade,
  message_id bigint references public.messages(id) on delete cascade,
  post_id bigint references public.posts(id) on delete cascade,
  comment_id bigint references public.comments(id) on delete cascade,
  emoji text,
  created_at timestamptz not null default now()
);
create index if not exists bot_events_bot on porch_private.bot_events (bot, id);
-- so that deleting a person, post or chat never has to read the whole list
create index if not exists bot_events_person on porch_private.bot_events (person);
create index if not exists bot_events_chat on porch_private.bot_events (chat_id);
create index if not exists bot_events_message on porch_private.bot_events (message_id);
create index if not exists bot_events_post on porch_private.bot_events (post_id);
create index if not exists bot_events_comment on porch_private.bot_events (comment_id);
alter table porch_private.bot_events enable row level security;
revoke all on porch_private.bot_events from public, anon, authenticated;

-- how often each bot did each thing in the running minute (one small row for each kind)
create table if not exists porch_private.bot_counts (
  bot uuid not null references public.bots(profile_id) on delete cascade,
  what text not null,
  since timestamptz not null default now(),
  n int not null default 1,
  primary key (bot, what)
);
alter table porch_private.bot_counts enable row level security;
revoke all on porch_private.bot_counts from public, anon, authenticated;

/** Counts one more; an error when there were too many in this minute. */
create or replace function porch_private.bot_slow(p_bot uuid, p_what text, p_most int)
returns void language plpgsql security definer set search_path = '' as $$
declare v_n int;
begin
  insert into porch_private.bot_counts as c (bot, what) values (p_bot, p_what)
  on conflict (bot, what) do update
    set n = case when c.since < now() - interval '1 minute' then 1 else c.n + 1 end,
        since = case when c.since < now() - interval '1 minute' then now() else c.since end
  returning n into v_n;
  if v_n > p_most then raise exception 'slow down: at most % % a minute', p_most, p_what; end if;
end $$;

/** The live channel of one bot: made from its key, so only its own program can work it out. */
create or replace function porch_private.bot_channel(p_bot uuid)
returns text language sql stable security definer set search_path = '' as $$
  select 'bot:' || left(encode(sha256(convert_to('live:' || key_hash, 'UTF8')), 'hex'), 40) from public.bots where profile_id = p_bot
$$;

/** Tells a running bot that there is something new. Never in the way of what a person was doing. */
create or replace function porch_private.bot_tell(p_bot uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if exists (select 1 from porch_private.bot_counts where bot = p_bot and what = 'updates' and since > now() - interval '5 minutes') then
    perform realtime.send('{}'::jsonb, 'new', porch_private.bot_channel(p_bot), false);
  end if;
exception when others then null;
end $$;

/** Writes down that something happened for a bot; not for other bots, nor when one of them blocked the other. */
create or replace function porch_private.bot_event(p_bot uuid, p_kind text, p_person uuid, p_chat uuid default null, p_message bigint default null,
  p_post bigint default null, p_comment bigint default null, p_emoji text default null)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if p_bot = p_person or not exists (select 1 from public.bots where profile_id = p_bot)
     or exists (select 1 from public.bots where profile_id = p_person) or public.blocked_either(p_bot, p_person) then return; end if;
  insert into porch_private.bot_events (bot, kind, person, chat_id, message_id, post_id, comment_id, emoji)
  values (p_bot, p_kind, p_person, p_chat, p_message, p_post, p_comment, p_emoji);
  perform porch_private.bot_tell(p_bot);
end $$;

create or replace function porch_private.on_message_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_bot uuid;
begin
  for v_bot in select b.profile_id from public.chat_members cm join public.bots b on b.profile_id = cm.profile_id
                where cm.chat_id = new.chat_id and cm.profile_id is distinct from new.sender_id loop
    if exists (select 1 from public.bots where profile_id = new.sender_id) then return null; end if;
    perform porch_private.bot_tell(v_bot);
  end loop;
  return null;
end $$;
drop trigger if exists messages_for_bots on public.messages;
create trigger messages_for_bots after insert on public.messages for each row when (new.kind = 'text' and new.sender_id is not null)
  execute function porch_private.on_message_for_bots();

create or replace function porch_private.on_post_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_bot uuid;
begin
  for v_bot in select b.profile_id from public.profiles p join public.bots b on b.profile_id = p.id
                where p.username in (select public.mentioned_usernames(new.body)) and public.can_see_post_as(p.id, new.id) loop
    perform porch_private.bot_event(v_bot, 'mention', new.author_id, p_post => new.id);
  end loop;
  return null;
end $$;
drop trigger if exists posts_for_bots on public.posts;
create trigger posts_for_bots after insert on public.posts for each row when (new.body like '%@%')
  execute function porch_private.on_post_for_bots();

-- One comment is one event for a bot: called by name, else an answer to its comment, else something under its post.
create or replace function porch_private.on_comment_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare r record;
begin
  for r in
    select distinct on (x.bot) x.bot, x.kind from (
      select p.id as bot, 'mention' as kind, 1 as rank from public.profiles p where p.username in (select public.mentioned_usernames(new.body))
      union all select c.author_id, 'reply', 2 from public.comments c where c.id = new.reply_to
      union all select p.author_id, 'comment', 3 from public.posts p where p.id = new.post_id
    ) x join public.bots b on b.profile_id = x.bot order by x.bot, x.rank
  loop
    if public.can_see_post_as(r.bot, new.post_id) then
      perform porch_private.bot_event(r.bot, r.kind, new.author_id, p_post => new.post_id, p_comment => new.id);
    end if;
  end loop;
  return null;
end $$;
drop trigger if exists comments_for_bots on public.comments;
create trigger comments_for_bots after insert on public.comments for each row execute function porch_private.on_comment_for_bots();

create or replace function porch_private.on_reaction_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_sender uuid; v_chat uuid;
begin
  select m.sender_id, m.chat_id into v_sender, v_chat from public.messages m join public.bots b on b.profile_id = m.sender_id
    join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = m.sender_id
   where m.id = new.message_id and m.deleted_at is null;
  if found then perform porch_private.bot_event(v_sender, 'reaction', new.profile_id, v_chat, new.message_id, p_emoji => new.emoji); end if;
  return null;
end $$;
drop trigger if exists reactions_for_bots on public.message_reactions;
create trigger reactions_for_bots after insert or update of emoji on public.message_reactions for each row
  execute function porch_private.on_reaction_for_bots();

create or replace function porch_private.on_member_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v public.chat_members := case when tg_op = 'DELETE' then old else new end; v_bot uuid;
begin
  -- not while a whole group or a whole profile is being deleted, nor for everybody a new group starts with
  if not exists (select 1 from public.chats where id = v.chat_id and kind = 'group' and created_at < now())
     or not exists (select 1 from public.profiles where id = v.profile_id) then return null; end if;
  if tg_op = 'INSERT' and exists (select 1 from public.bots where profile_id = v.profile_id) then
    insert into porch_private.bot_events (bot, kind, chat_id) values (v.profile_id, 'added', v.chat_id);
    perform porch_private.bot_tell(v.profile_id);
    return null;
  end if;
  for v_bot in select b.profile_id from public.chat_members cm join public.bots b on b.profile_id = cm.profile_id
                where cm.chat_id = v.chat_id and cm.profile_id <> v.profile_id loop
    perform porch_private.bot_event(v_bot, case when tg_op = 'INSERT' then 'join' else 'leave' end, v.profile_id, v.chat_id);
  end loop;
  return null;
end $$;
drop trigger if exists members_for_bots on public.chat_members;
create trigger members_for_bots after insert or delete on public.chat_members for each row execute function porch_private.on_member_for_bots();

-- A group always keeps a person as an admin: now that bots can be made admins, one of them alone isn't enough.
create or replace function public.chat_keep_admin()
returns trigger language plpgsql security definer set search_path to 'public' as $$
begin
  if old.role = 'admin' and not exists (
    select 1 from public.chat_members cm where cm.chat_id = old.chat_id and cm.role = 'admin'
       and not exists (select 1 from public.bots b where b.profile_id = cm.profile_id)) then
    update public.chat_members set role = 'admin'
     where id = (select cm.id from public.chat_members cm where cm.chat_id = old.chat_id
                  order by exists (select 1 from public.bots b where b.profile_id = cm.profile_id), cm.joined_at limit 1);
  end if;
  return null;
end $$;

create or replace function porch_private.tidy_daily()
returns void language sql security definer set search_path = '' as $$
  delete from public.app_time where day < current_date - 90;
  delete from porch_private.removed_content where removed_at < now() - interval '30 days';
  delete from porch_private.bot_events where created_at < now() - interval '3 days';
$$;

-- ------------------------------------------------------------------ how things look to a bot
create or replace function porch_private.bot_person(p uuid)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', id, 'username', username, 'name', display_name, 'avatar', avatar_url, 'is_bot', is_bot) from public.profiles where id = p
$$;

create or replace function porch_private.bot_post_json(p_bot uuid, p_post bigint)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', p.id, 'from', porch_private.bot_person(p.author_id), 'text', p.body, 'at', p.created_at, 'video', p.video is not null,
    'photos', case when p.image_url is null then '[]'::jsonb else to_jsonb(array[p.image_url] || p.additional_image_urls) end,
    'quote', (select jsonb_build_object('id', q.id, 'from', porch_private.bot_person(q.author_id), 'text', q.body)
                from public.posts q where q.id = p.quote_of and public.can_see_post_as(p_bot, q.id)))
    from public.posts p where p.id = p_post and public.can_see_post_as(p_bot, p.id)
$$;

create or replace function porch_private.bot_comment_json(p_bot uuid, p_comment bigint)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', c.id, 'from', porch_private.bot_person(c.author_id), 'text', c.body, 'photo', c.image_url, 'reply_to', c.reply_to, 'at', c.created_at)
    from public.comments c where c.id = p_comment and not public.blocked_either(p_bot, c.author_id)
$$;

/** The message somebody replied to: only from after the bot was added, unless the person is speaking to the bot. */
create or replace function porch_private.bot_quote_json(p_bot uuid, p_message bigint, p_since timestamptz)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('id', q.id, 'from', porch_private.bot_person(q.sender_id), 'text', q.body, 'mine', q.sender_id = p_bot,
    'photos', case when q.image_url is null then '[]'::jsonb else to_jsonb(array[q.image_url] || q.additional_image_urls) end)
    from public.messages q where q.id = p_message and q.deleted_at is null and q.created_at >= p_since
      and (q.expires_at is null or q.expires_at > statement_timestamp())
$$;

-- ------------------------------------------------------------------ what's new
/**
 * Everything new for a bot, oldest first. Without p_after: only where "now" is. Send back `next` each time.
 * `more`: ask again at once. `live`: the channel that says when there is something new.
 */
create or replace function public.bot_updates(p_key text, p_after text default null, p_limit int default 50)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
  v_name text; v_m bigint; v_e bigint; v_max int := least(greatest(coalesce(p_limit, 50), 1), 100);
  v_out jsonb; v_m2 bigint; v_e2 bigint; v_nm int; v_ne int; v_held boolean;
begin
  perform porch_private.bot_slow(v_bot, 'updates', 120);
  if p_after is null then
    return jsonb_build_object('next', (select coalesce(max(id), 0) from public.messages) || '.' || (select coalesce(max(id), 0) from porch_private.bot_events),
      'more', false, 'live', porch_private.bot_channel(v_bot), 'updates', '[]'::jsonb);
  end if;
  if p_after !~ '^\d{1,18}\.\d{1,18}$' then raise exception 'p_after must be the "next" from your last answer'; end if;
  v_m := split_part(p_after, '.', 1)::bigint; v_e := split_part(p_after, '.', 2)::bigint;
  delete from porch_private.bot_events where bot = v_bot and id <= v_e;   -- heard
  select username into v_name from public.profiles where id = v_bot;

  with fresh as materialized (
    select m.id, m.chat_id, m.sender_id, m.body, m.reply_to, m.created_at, m.image_url, m.additional_image_urls, m.audio_url, m.video, m.poll, m.forwarded, m.call, m.coins,
           cm.joined_at,
           -- somebody else is still in the middle of sending: wait for theirs, or a lower number would be passed over
           m.created_at > now() - interval '10 seconds' and age(m.xmin) <= age(pg_snapshot_xmin(pg_current_snapshot())::xid)
             and m.xmin <> pg_current_xact_id()::xid as unsure
      from public.chat_members cm
      cross join lateral (select x.*, x.xmin from public.messages x where x.chat_id = cm.chat_id and x.id > v_m
                                and x.kind = 'text' and x.deleted_at is null and x.created_at >= cm.joined_at
                                and (x.expires_at is null or x.expires_at > statement_timestamp())
                                and x.sender_id is not null and x.sender_id <> v_bot
                                and not exists (select 1 from public.bots b where b.profile_id = x.sender_id)
                          order by x.id limit v_max) m
     where cm.profile_id = v_bot order by m.id limit v_max
  ), sure as (
    select * from fresh f where not f.unsure and not exists (select 1 from fresh g where g.unsure and g.id < f.id)
  ), msgs as (
    select s.*, c.kind as chat_kind, c.name as chat_name, (c.kind = 'direct' or v_name in (select public.mentioned_usernames(s.body))
             or exists (select 1 from public.messages q where q.id = s.reply_to and q.sender_id = v_bot)) as for_me
      from sure s join public.chats c on c.id = s.chat_id
  ), happened as materialized (
    select e.* from porch_private.bot_events e where e.bot = v_bot and e.id > v_e order by e.id limit v_max
  ), everything as (
    select created_at as at, id, jsonb_strip_nulls(jsonb_build_object('type', 'message', 'at', created_at, 'for_me', for_me,
        'chat', jsonb_build_object('id', chat_id, 'kind', chat_kind, 'name', chat_name),
        'from', porch_private.bot_person(sender_id),
        'message', jsonb_build_object('id', id, 'text', body, 'forwarded', forwarded,
          'photos', case when image_url is null then '[]'::jsonb else to_jsonb(array[image_url] || additional_image_urls) end,
          'kind', case when video is not null then 'video' when audio_url is not null then 'voice' when poll is not null then 'poll' when call is not null then 'call'
                       when coins is not null then 'coins' when image_url is not null then 'photo' else 'text' end,
          'reply_to', case when reply_to is not null then porch_private.bot_quote_json(v_bot, reply_to, case when for_me then '-infinity' else joined_at end) end))) as j
      from msgs
    union all
    select created_at, id, jsonb_strip_nulls(jsonb_build_object('type', kind, 'at', created_at, 'for_me', kind <> 'join' and kind <> 'leave',
        'from', porch_private.bot_person(person), 'emoji', emoji, 'message', case when message_id is not null then jsonb_build_object('id', message_id) end,
        'chat', (select jsonb_build_object('id', c.id, 'kind', c.kind, 'name', c.name) from public.chats c where c.id = chat_id),
        'post', porch_private.bot_post_json(v_bot, post_id), 'comment', porch_private.bot_comment_json(v_bot, comment_id),
        'reply_to', (select porch_private.bot_comment_json(v_bot, c.reply_to) from public.comments c where c.id = comment_id)))
      from happened h
     -- since then taken out of the chat, or the post is no longer for it to see
     where (h.chat_id is null or exists (select 1 from public.chat_members cm where cm.chat_id = h.chat_id and cm.profile_id = v_bot))
       and (h.post_id is null or public.can_see_post_as(v_bot, h.post_id))
  )
  select coalesce((select jsonb_agg(j order by at, id) from everything), '[]'::jsonb), (select max(id) from sure), (select max(id) from happened),
         (select count(*) from sure), (select count(*) from happened), exists (select 1 from fresh where unsure)
    into v_out, v_m2, v_e2, v_nm, v_ne, v_held;
  return jsonb_build_object('next', coalesce(v_m2, v_m) || '.' || coalesce(v_e2, v_e), 'more', v_held or v_nm = v_max or v_ne = v_max,
    'live', porch_private.bot_channel(v_bot), 'updates', v_out);
end $$;

-- ------------------------------------------------------------------ chats
/** Sends words, a photo (from the photo helper) or a poll. The same p_once twice sends one message. */
create or replace function public.bot_send(p_key text, p_chat uuid, p_text text default '', p_reply_to bigint default null, p_photo text default null,
  p_poll jsonb default null, p_once uuid default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if not public.can_send(p_chat, v_bot) then raise exception 'bot is not in this chat'; end if;
  if p_once is not null then
    select id into v_id from public.messages where sender_id = v_bot and chat_id = p_chat and client_id = p_once;
    if found then return v_id; end if;
  end if;
  if (select count(*) from public.messages where sender_id = v_bot and created_at > now() - interval '1 minute') >= 30 then
    raise exception 'slow down: at most 30 messages a minute';
  end if;
  if p_photo is not null and not (split_part(p_photo, '/', 2) = v_bot::text and split_part(p_photo, '/', 3) = p_chat::text
       and exists (select 1 from public.stored_files where bucket = 'chat-media' and 'chat-media/' || name = p_photo)) then
    raise exception 'photo not found: upload it for this chat first';
  end if;
  if trim(coalesce(p_text, '')) = '' and p_photo is null then raise exception 'write something or add a photo'; end if;
  insert into public.messages (chat_id, sender_id, body, reply_to, image_url, poll, client_id)
  values (p_chat, v_bot, left(coalesce(p_text, ''), 4000), p_reply_to, p_photo, p_poll, p_once) returning id into v_id;
  return v_id;
end $$;

/** Changes the words of its own message. */
create or replace function public.bot_edit_message(p_key text, p_message bigint, p_text text)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'edits', 30);
  if trim(coalesce(p_text, '')) = '' then raise exception 'write something'; end if;
  update public.messages set body = left(p_text, 4000)
   where id = p_message and sender_id = v_bot and deleted_at is null and public.can_send(chat_id, v_bot);
  if not found then raise exception 'not a message of this bot'; end if;
end $$;

/** Takes back its own message. */
create or replace function public.bot_delete_message(p_key text, p_message bigint)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_photo text;
begin
  perform porch_private.bot_slow(v_bot, 'edits', 30);
  select image_url into v_photo from public.messages where id = p_message and sender_id = v_bot and deleted_at is null;
  if not found then raise exception 'not a message of this bot'; end if;
  update public.messages set deleted_at = now() where id = p_message;
end $$;

/** One reaction on a message in its chats; without an emoji it is taken away. */
create or replace function public.bot_react(p_key text, p_message bigint, p_emoji text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'reactions', 60);
  if not exists (select 1 from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = v_bot
                  where m.id = p_message and m.deleted_at is null and m.kind = 'text' and m.created_at >= cm.joined_at and public.can_send(m.chat_id, v_bot)) then
    raise exception 'message not found';
  end if;
  if p_emoji is null then delete from public.message_reactions where message_id = p_message and profile_id = v_bot; return; end if;
  if not public.is_reaction(p_emoji) then raise exception 'one emoji only'; end if;
  insert into public.message_reactions (message_id, profile_id, emoji) values (p_message, v_bot, p_emoji)
  on conflict (message_id, profile_id) do update set emoji = excluded.emoji;
end $$;

/** The three dots, for a few seconds. */
create or replace function public.bot_typing(p_key text, p_chat uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'typing', 30);
  if not public.can_send(p_chat, v_bot) then raise exception 'bot is not in this chat'; end if;
  begin
    perform realtime.send(jsonb_build_object('id', v_bot), 'typing', 'typing:' || p_chat, false);
  exception when others then null; end;
end $$;

/** A chat it is in, with its people. */
create or replace function public.bot_chat(p_key text, p_chat uuid)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'questions', 60);
  if not exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = v_bot) then raise exception 'bot is not in this chat'; end if;
  return (select jsonb_build_object('id', c.id, 'kind', c.kind, 'name', c.name,
      'bot_is_admin', exists (select 1 from public.chat_members where chat_id = c.id and profile_id = v_bot and role = 'admin'),
      'members', (select jsonb_agg(porch_private.bot_person(cm.profile_id) || jsonb_build_object('admin', cm.role = 'admin', 'nickname', cm.nickname, 'joined_at', cm.joined_at)
                         order by cm.joined_at, cm.id) from public.chat_members cm where cm.chat_id = c.id))
    from public.chats c where c.id = p_chat);
end $$;

/**
 * Helping to run a group; people have to make the bot an admin first (nicknames and leaving work without).
 * p_do: rename, remove, nickname, pin, unpin, leave. It can't remove admins, add people or make admins.
 */
create or replace function public.bot_group(p_key text, p_chat uuid, p_do text, p_person uuid default null, p_text text default null, p_message bigint default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_role text; v_nick text := nullif(left(trim(coalesce(p_text, '')), 40), '');
begin
  perform porch_private.bot_slow(v_bot, 'group changes', 20);
  select cm.role into v_role from public.chat_members cm join public.chats c on c.id = cm.chat_id and c.kind = 'group'
   where cm.chat_id = p_chat and cm.profile_id = v_bot;
  if not found then raise exception 'bot is not in this group'; end if;
  if p_do = 'leave' then
    delete from public.chat_members where chat_id = p_chat and profile_id = v_bot;
    perform public.chat_event(p_chat, v_bot, public.pname(v_bot) || ' left the group');
    return;
  elsif p_do = 'nickname' then
    update public.chat_members set nickname = v_nick where chat_id = p_chat and profile_id = p_person and nickname is distinct from v_nick;
    if found then
      perform public.chat_event(p_chat, v_bot, case when v_nick is null then public.pname(v_bot) || ' cleared the nickname for ' || public.pname(p_person)
        else public.pname(v_bot) || ' set the nickname for ' || public.pname(p_person) || ' to ' || v_nick end);
    end if;
    return;
  end if;
  if v_role <> 'admin' then raise exception 'the bot is not an admin of this group'; end if;
  if p_do = 'rename' then
    if trim(coalesce(p_text, '')) = '' then raise exception 'name needed'; end if;
    update public.chats set name = left(trim(p_text), 60) where id = p_chat;
    perform public.chat_event(p_chat, v_bot, public.pname(v_bot) || ' named the group ' || left(trim(p_text), 60));
  elsif p_do = 'remove' then
    delete from public.chat_members where chat_id = p_chat and profile_id = p_person and role <> 'admin' and profile_id <> v_bot;
    if not found then raise exception 'not in the group, or an admin'; end if;
    perform public.chat_event(p_chat, v_bot, public.pname(v_bot) || ' removed ' || public.pname(p_person));
  elsif p_do = 'pin' then
    if not exists (select 1 from public.messages where id = p_message and chat_id = p_chat and kind = 'text' and deleted_at is null and expires_at is null) then
      raise exception 'message not found';
    end if;
    perform pg_advisory_xact_lock(hashtextextended('message_pins:' || p_chat::text, 0));
    if (select count(*) from public.message_pins where chat_id = p_chat) >= 50 then raise exception 'too many pinned messages'; end if;
    insert into public.message_pins (chat_id, message_id) values (p_chat, p_message) on conflict do nothing;
  elsif p_do = 'unpin' then
    delete from public.message_pins where chat_id = p_chat and message_id = p_message;
  else raise exception 'unknown: use rename, remove, nickname, pin, unpin or leave';
  end if;
end $$;

-- ------------------------------------------------------------------ posts and comments
/** Is the bot wanted under this post: its own, somebody called it there in the last week, or answered it there. */
create or replace function porch_private.bot_called(p_bot uuid, p_post bigint)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.posts where id = p_post and author_id = p_bot)
      or exists (select 1 from public.mentions mn left join public.comments c on c.id = mn.comment_id
                  where mn.mentioned = p_bot and mn.created_at > now() - interval '7 days' and (mn.post_id = p_post or c.post_id = p_post))
      or exists (select 1 from public.comments c join public.comments a on a.reply_to = c.id
                  where c.post_id = p_post and c.author_id = p_bot and a.author_id <> p_bot and a.created_at > now() - interval '7 days')
$$;

/** A post with its newest comments: where the bot was called, its own, or any public one with permission to read the feed. */
create or replace function public.bot_get_post(p_key text, p_post bigint)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v jsonb;
begin
  perform porch_private.bot_slow(v_bot, 'questions', 60);
  if (select can_read from public.bots where profile_id = v_bot) = 'yes' or porch_private.bot_called(v_bot, p_post) then
    v := porch_private.bot_post_json(v_bot, p_post);
  end if;
  if v is null then raise exception 'post not found, or nobody called the bot there'; end if;
  return v || jsonb_build_object('comments', coalesce((select jsonb_agg(x.j order by x.id) from (
    select c.id, porch_private.bot_comment_json(v_bot, c.id) as j from public.comments c where c.post_id = p_post order by c.id desc limit 30) x where x.j is not null), '[]'::jsonb));
end $$;

/** Comments under a post where it is wanted; anywhere it can see only with permission to post. */
create or replace function public.bot_comment(p_key text, p_post bigint, p_text text, p_reply_to bigint default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  perform porch_private.bot_slow(v_bot, 'comments', 10);
  if not public.can_see_post_as(v_bot, p_post)
     or not ((select can_post from public.bots where profile_id = v_bot) = 'yes' or porch_private.bot_called(v_bot, p_post)) then
    raise exception 'post not found, or nobody called the bot there';
  end if;
  if public.comment_allowed(p_post, v_bot) is not true then raise exception 'comments are limited on this post'; end if;
  if (select count(*) from public.comments where author_id = v_bot and created_at > now() - interval '1 hour') >= 100 then
    raise exception 'slow down: at most 100 comments an hour';
  end if;
  if trim(coalesce(p_text, '')) = '' then raise exception 'write something'; end if;
  insert into public.comments (post_id, author_id, body, reply_to) values (p_post, v_bot, left(trim(p_text), 500), p_reply_to) returning id into v_id;
  return v_id;
end $$;

/** Reacts to a post where it may comment; without an emoji it is taken away. */
create or replace function public.bot_like(p_key text, p_post bigint, p_emoji text default 'love')
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'reactions', 60);
  if p_emoji is null then delete from public.likes where post_id = p_post and user_id = v_bot; return; end if;
  if not public.is_reaction(p_emoji) then raise exception 'one emoji only'; end if;
  if not public.can_see_post_as(v_bot, p_post)
     or not ((select can_post from public.bots where profile_id = v_bot) = 'yes' or porch_private.bot_called(v_bot, p_post)) then
    raise exception 'post not found, or nobody called the bot there';
  end if;
  insert into public.likes (post_id, user_id, kind) values (p_post, v_bot, p_emoji) on conflict (post_id, user_id) do update set kind = excluded.kind;
end $$;

/** Posts on its own profile (an admin has to allow posting), with a photo if there is one. */
create or replace function public.bot_post(p_key text, p_text text default '', p_photo text default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if (select can_post from public.bots where profile_id = v_bot) <> 'yes' then raise exception 'posting needs approval: ask in Settings > Developer'; end if;
  if (select count(*) from public.posts where author_id = v_bot and created_at > now() - interval '1 hour') >= 10 then
    raise exception 'slow down: at most 10 posts an hour';
  end if;
  if p_photo is not null and not exists (select 1 from public.stored_files where bucket = 'photos' and profile_id = v_bot
       and name = split_part(p_photo, '/object/public/photos/', 2)) then
    raise exception 'photo not found: upload it first';
  end if;
  if trim(coalesce(p_text, '')) = '' and p_photo is null then raise exception 'write something or add a photo'; end if;
  insert into public.posts (author_id, body, image_url) values (v_bot, left(coalesce(p_text, ''), 2000), p_photo) returning id into v_id;
  return v_id;
end $$;

/** Deletes its own post or comment. */
create or replace function public.bot_delete(p_key text, p_post bigint default null, p_comment bigint default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'edits', 30);
  if p_comment is not null then delete from public.comments where id = p_comment and author_id = v_bot;
  else delete from public.posts where id = p_post and author_id = v_bot; end if;
  if not found then raise exception 'not from this bot'; end if;
end $$;

-- ------------------------------------------------------------------ photos (asked by the file helper, cloudflare/photos.js)
/** May this bot save a photo, for a chat or (without one) for a post? Its new name, or why not, as "no: …". */
create or replace function public.bot_file_add(p_key text, p_chat uuid, p_bytes bigint, p_type text)
returns text language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_end text; v_name text; v_bucket text := case when p_chat is null then 'photos' else 'chat-media' end;
begin
  v_end := case p_type when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif' end;
  if v_end is null then return 'no: only jpg, png, webp and gif'; end if;
  if p_bytes is null or p_bytes < 1 or p_bytes > 2 * 1048576 then return 'no: a photo can be 2 MB at most'; end if;
  if p_chat is not null and not public.can_send(p_chat, v_bot) then return 'no: bot is not in this chat'; end if;
  if p_chat is null and (select can_post from public.bots where profile_id = v_bot) <> 'yes' then return 'no: posting needs approval'; end if;
  perform pg_advisory_xact_lock(hashtextextended('file_add:' || v_bot, 0));
  if (select coalesce(sum(bytes), 0) + p_bytes from public.stored_files where profile_id = v_bot and created_at > now() - interval '1 day') > 50 * 1048576 then
    return 'no: 50 MB of photos a day at most';
  end if;
  if (select coalesce(sum(bytes), 0) + p_bytes from public.stored_files) > 9 * 1073741824::bigint then return 'no: there is no room left'; end if;
  v_name := v_bot || '/' || case when p_chat is null then '' else p_chat || '/' end || gen_random_uuid() || '.' || v_end;
  insert into public.stored_files (bucket, name, profile_id, bytes) values (v_bucket, v_name, v_bot, p_bytes);
  return v_name;
end $$;

/** May this bot open a photo from a chat it is in (sent after it was added, or sent by itself)? */
create or replace function public.bot_file_open(p_key text, p_name text)
returns boolean language plpgsql volatile security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'questions', 60);
  if p_name !~ '^[0-9a-f-]{36}/[0-9a-f-]{36}/[A-Za-z0-9_.-]{1,120}$' then return false; end if;
  return exists (select 1 from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = v_bot
    where m.chat_id = split_part(p_name, '/', 2)::uuid and m.deleted_at is null and m.created_at >= cm.joined_at
      and (m.expires_at is null or m.expires_at > now())
      and (m.image_url = 'chat-media/' || p_name or m.additional_image_urls @> array['chat-media/' || p_name]));
end $$;

-- ------------------------------------------------------------------ who may call what
do $$
declare f text;
begin
  foreach f in array array['bot_updates(text,text,int)', 'bot_send(text,uuid,text,bigint,text,jsonb,uuid)', 'bot_edit_message(text,bigint,text)', 'bot_delete_message(text,bigint)',
    'bot_react(text,bigint,text)', 'bot_typing(text,uuid)', 'bot_chat(text,uuid)', 'bot_group(text,uuid,text,uuid,text,bigint)', 'bot_get_post(text,bigint)',
    'bot_comment(text,bigint,text,bigint)', 'bot_like(text,bigint,text)', 'bot_post(text,text,text)', 'bot_delete(text,bigint,bigint)',
    'bot_file_add(text,uuid,bigint,text)', 'bot_file_open(text,text)'] loop
    execute format('revoke all on function public.%s from public, anon, authenticated', f);
    execute format('grant execute on function public.%s to anon, authenticated', f);   -- the key inside decides
  end loop;
  for f in select p.oid::regprocedure::text from pg_proc p where p.pronamespace = 'porch_private'::regnamespace
            and (p.proname like 'bot\_%' or p.proname like 'on\_%\_for\_bots' or p.proname = 'tidy_daily') loop
    execute format('revoke all on function %s from public, anon, authenticated', f);
  end loop;
end $$;
revoke all on function public.chat_keep_admin() from public, anon, authenticated;

notify pgrst, 'reload schema';
commit;
