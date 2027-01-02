-- 202: bots can do more of what people do (the owner's wish, 2 Jan 2027): add people to a group, start a group for
-- their maker, put up stories, share somebody's post with words, correct their own posts and write their own bio.
-- Safe to re-run. What stays as it was: a bot never writes to somebody first and never makes or removes admins.
-- People a bot adds are always ASKED (an invitation among their message requests, 193): nobody lands in a group because
-- of a program, and until they accept they read nothing. The bot has to be an admin there.
begin;

do $$
declare d text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if position('bots.invites_per_day' in d) = 0 then
    if position('    (''bots.on''' in d) = 0 then raise exception 'migration 202: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', $r$    ('bots.invites_per_day',       'Bots',         'People a bot can invite to groups a day', '0 = bots can''t invite anyone.', 20, 0, 1000),
    ('bots.stories_per_day',       'Bots',         'Stories a day, each bot',           'Only bots that may post.', 10, 0, 100),
    ('bots.on'$r$);
  end if;
end $$;

/** Asks somebody into a group where the bot is an admin: 'member' (is in it already) or 'invited'. Never says that somebody said no. */
create or replace function public.bot_invite(p_key text, p_chat uuid, p_person uuid default null, p_username text default null)
returns text language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_role text; t public.profiles;
begin
  perform porch_private.bot_slow(v_bot, 'group changes', 20);
  perform 1 from public.chats where id = p_chat and kind = 'group' for update;
  select role into v_role from public.chat_members where chat_id = p_chat and profile_id = v_bot;
  if v_role is null or not exists (select 1 from public.chats where id = p_chat and kind = 'group') then raise exception 'bot is not in this group'; end if;
  if v_role <> 'admin' then raise exception 'the bot is not an admin of this group'; end if;
  select * into t from public.profiles where id = p_person or (p_person is null and username = ltrim(lower(trim(p_username)), '@'));
  if t.id is null or t.id = v_bot then raise exception 'person not found'; end if;
  if exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = t.id) then return 'member'; end if;
  if t.is_bot then raise exception 'people add bots to a group, bots don''t'; end if;
  if not public.can_reach(v_bot, t.id) then raise exception 'this person can''t be invited'; end if;
  -- a member wanted to add them and waits for an admin: the bot is one, so they are asked now
  delete from porch_private.group_invites where chat_id = p_chat and profile_id = t.id and answer = 'asked';
  if exists (select 1 from porch_private.group_invites where chat_id = p_chat and profile_id = t.id and not taken_back) then return 'invited'; end if;
  if (select count(*) from public.chat_members where chat_id = p_chat)
     + (select count(*) from porch_private.group_invites where chat_id = p_chat and not taken_back) >= 100 then raise exception 'the group is full'; end if;
  perform pg_advisory_xact_lock(hashtextextended('group_invites:' || v_bot, 0));
  if (select count(*) from porch_private.group_invites where invited_by = v_bot and created_at > now() - interval '1 day') >= public.rule('bots.invites_per_day') then
    raise exception 'enough for today: at most % invitations a day', public.rule('bots.invites_per_day');
  end if;
  if porch_private.add_to_group(p_chat, v_bot, t.id) is not null then
    perform public.chat_event(p_chat, v_bot, public.pname(v_bot) || ' invited ' || public.pname(t.id));
  end if;
  return 'invited';
end $$;

/** A new group with the bot's maker in it, who owns it; the bot is an admin. Others are asked with bot_invite. */
create or replace function public.bot_new_group(p_key text, p_name text, p_for uuid)
returns uuid language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_name text := left(trim(coalesce(p_name, '')), 60); v_id uuid;
begin
  if not exists (select 1 from public.bots b join public.profile_owners o on o.owner_id = b.owner_id where b.profile_id = v_bot and o.profile_id = p_for)
     or public.blocked_either(v_bot, p_for) then
    raise exception 'a bot can start a group only for its maker';
  end if;
  if v_name = '' then raise exception 'name needed'; end if;
  perform pg_advisory_xact_lock(hashtextextended('bot_new_group:' || v_bot, 0));
  -- the same question sent again because the answer got lost
  select c.id into v_id from public.chats c join public.chat_members m on m.chat_id = c.id and m.profile_id = v_bot
   where c.kind = 'group' and c.created_by = p_for and c.name = v_name and c.created_at > now() - interval '2 minutes' limit 1;
  if v_id is not null then return v_id; end if;
  perform porch_private.bot_slow(v_bot, 'new groups', 3);
  if (select n from porch_private.bot_days where bot = v_bot and what = 'new groups' and day = (now() at time zone 'Asia/Dhaka')::date) > 10 then
    raise exception 'enough for today: at most 10 new groups a day';
  end if;
  insert into public.chats (kind, name, created_by) values ('group', v_name, p_for) returning id into v_id;
  insert into public.chat_members (chat_id, profile_id, role, creator) values (v_id, p_for, 'admin', true), (v_id, v_bot, 'admin', false);
  perform public.chat_event(v_id, v_bot, public.pname(v_bot) || ' created the group');
  return v_id;
end $$;

/** A story everyone can see, for a day: words, a photo, or both. Needs permission to post. */
create or replace function public.bot_story(p_key text, p_text text default '', p_photo text default null, p_color text default null, p_once uuid default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if (select can_post from public.bots where profile_id = v_bot) <> 'yes' then raise exception 'posting needs approval: ask in Settings > Developer'; end if;
  if p_once is not null then v_id := porch_private.bot_again(v_bot, 'story', p_once); end if;
  if v_id is not null then return v_id; end if;
  perform porch_private.bot_slow(v_bot, 'stories', 5);
  if (select count(*) from public.stories where profile_id = v_bot and created_at > now() - interval '1 day') >= public.rule('bots.stories_per_day') then
    raise exception 'enough for today: at most % stories a day', public.rule('bots.stories_per_day');
  end if;
  if p_photo is not null and not exists (select 1 from public.stored_files where bucket = 'photos' and profile_id = v_bot
       and name = split_part(p_photo, '/object/public/photos/', 2)) then
    raise exception 'photo not found: upload it first';
  end if;
  if trim(coalesce(p_text, '')) = '' and p_photo is null then raise exception 'write something or add a photo'; end if;
  if char_length(p_text) > 200 then raise exception 'a story has 200 letters at most'; end if;
  if p_color is not null and p_color !~ '^#[0-9a-fA-F]{6}$' then raise exception 'a color looks like #d9692b'; end if;
  insert into public.stories (profile_id, image_url, text_body, bg, audience)
  values (v_bot, p_photo, trim(coalesce(p_text, '')), coalesce(p_color, '#d9692b'), 'everyone') returning id into v_id;
  update porch_private.bot_once set id = v_id where bot = v_bot and what = 'story' and once = p_once;
  return v_id;
end $$;

create or replace function public.bot_delete_story(p_key text, p_story bigint)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'edits', 30);
  delete from public.stories where id = p_story and profile_id = v_bot;
  if not found then raise exception 'not from this bot'; end if;
end $$;

/** Shares a post everyone can see, with words of the bot's own above it. Counts as a post. */
create or replace function public.bot_quote(p_key text, p_post bigint, p_text text, p_once uuid default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if not public.can_see_post_as(v_bot, p_post) or not exists (select 1 from public.posts where id = p_post and audience = 'public' and community_id is null) then
    raise exception 'post not found, or not for everyone';
  end if;
  if trim(coalesce(p_text, '')) = '' then raise exception 'write something'; end if;
  v_id := public.bot_post(p_key => p_key, p_once => p_once, p_text => p_text);
  update public.posts set quote_of = p_post where id = v_id and quote_of is null and author_id = v_bot;
  return v_id;
end $$;

/** Corrects one of its own posts; what it said before can be seen, like with people. */
create or replace function public.bot_edit_post(p_key text, p_post bigint, p_text text)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  if (select can_post from public.bots where profile_id = v_bot) <> 'yes' then raise exception 'posting needs approval: ask in Settings > Developer'; end if;
  perform porch_private.bot_slow(v_bot, 'edits', 30);
  if trim(coalesce(p_text, '')) = '' then raise exception 'write something'; end if;
  update public.posts set body = left(p_text, 2000) where id = p_post and author_id = v_bot;
  if not found then raise exception 'not from this bot'; end if;
end $$;

/** Its own bio. The name and the pictures stay its maker's. */
create or replace function public.bot_set_bio(p_key text, p_text text)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'edits', 30);
  if char_length(trim(coalesce(p_text, ''))) > 160 then raise exception 'a bio has 160 letters at most'; end if;
  update public.profiles set bio = trim(coalesce(p_text, '')) where id = v_bot;
end $$;

/**
 * "Seen", before it answers or instead of an answer. Told the way the apps do it (at once over the chat's channel, and kept).
 * Never in a chat it wasn't accepted in, only forwards, and only for a message that is really there.
 */
create or replace function public.bot_seen(p_key text, p_chat uuid, p_message bigint)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'seen', 60);
  update public.chat_members cm set last_read_id = p_message
   where cm.chat_id = p_chat and cm.profile_id = v_bot and cm.request_state = 'open' and cm.last_read_id < p_message
     and exists (select 1 from public.messages m where m.id = p_message and m.chat_id = p_chat and m.created_at >= cm.joined_at);
  if not found then return; end if;
  begin
    perform realtime.send(jsonb_build_object('id', v_bot, 'm', p_message), 'seen', 'typing:' || p_chat, false);
  exception when others then null; end;
end $$;

revoke all on function public.bot_seen(text, uuid, bigint), public.bot_invite(text, uuid, uuid, text), public.bot_new_group(text, text, uuid), public.bot_story(text, text, text, text, uuid),
  public.bot_delete_story(text, bigint), public.bot_quote(text, bigint, text, uuid), public.bot_edit_post(text, bigint, text), public.bot_set_bio(text, text) from public;
-- the key inside decides, like for every bot function
grant execute on function public.bot_seen(text, uuid, bigint), public.bot_invite(text, uuid, uuid, text), public.bot_new_group(text, text, uuid), public.bot_story(text, text, text, text, uuid),
  public.bot_delete_story(text, bigint), public.bot_quote(text, bigint, text, uuid), public.bot_edit_post(text, bigint, text), public.bot_set_bio(text, text) to anon, authenticated;

notify pgrst, 'reload schema';
commit;
