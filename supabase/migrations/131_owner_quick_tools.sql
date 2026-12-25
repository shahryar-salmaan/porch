-- 131: quicker tools for the owner. OWNER role only; never give any of this to admins, moderators or support.
--  1. Remove a message or a reaction at once in a chat the owner is in, from the chat itself.
--  2. Remove things from inside "See as them". The view stays read-only: the owner removes it as the owner,
--     with the view's own reason, and only from chats whose opening was logged.
--  3. How active one person is: time in Porch, messages, posts, comments, likes, coins. Numbers only.
--  4. Who posts and comments the most.
--  5. An investigation also says how much people write back, and in which groups (reason and code, as before).
-- Everything removed is logged, the person is told, and the words of a removed message are kept only in
-- message_removals (096). Nothing here changes what a message says. Safe to run more than once.
begin;

-- ------------------------------------------------------------------ 1. removing in the owner's own chats
create or replace function porch_private.remove_message(p_message bigint, p_reason text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare r public.messages; v_reason text := left(trim(coalesce(p_reason, '')), 500);
begin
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

create or replace function porch_private.remove_reaction(p_message bigint, p_profile uuid, p_reason text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v_emoji text;
begin
  delete from public.message_reactions where message_id = p_message and profile_id = p_profile returning emoji into v_emoji;
  if v_emoji is null then return; end if;
  perform public.give_notice(p_profile, 'message', 'We removed your reaction',
    'We removed a reaction you left on a chat message because it goes against the Porch rules.');
  perform public.audit('chat.reaction_removed', p_profile, jsonb_build_object('message_id', p_message, 'reason', left(trim(coalesce(p_reason, '')), 500)));
end;
$$;
revoke all on function porch_private.remove_message(bigint, text), porch_private.remove_reaction(bigint, uuid, text)
  from public, anon, authenticated;

-- The investigation's own functions (096), now sharing the steps above. Their rules are the same.
create or replace function public.owner_remove_message(p_message bigint, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
begin
  perform porch_private.require_owner_investigation(p_reason);
  perform porch_private.remove_message(p_message, p_reason);
end;
$$;
create or replace function public.owner_remove_reaction(p_message bigint, p_profile uuid, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
begin
  perform porch_private.require_owner_investigation(p_reason);
  perform porch_private.remove_reaction(p_message, p_profile, p_reason);
end;
$$;

-- p_profile empty: the message. Otherwise that person's reaction to it.
-- No code or typed reason: the owner is in this chat and sees it anyway.
create or replace function public.owner_remove_in_chat(p_message bigint, p_profile uuid default null)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if not exists (select 1 from public.messages m
                   join public.chat_members cm on cm.chat_id = m.chat_id
                   join public.profile_owners po on po.profile_id = cm.profile_id and po.owner_id = auth.uid()
                  where m.id = p_message) then
    raise exception 'not_allowed';
  end if;
  if p_profile is null then perform porch_private.remove_message(p_message, 'Removed by the owner in a chat they are in');
  else perform porch_private.remove_reaction(p_message, p_profile, 'Removed by the owner in a chat they are in'); end if;
end;
$$;

-- A note above the chats list.
create or replace function porch_private.remove_note(p_profile uuid, p_reason text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v_body text;
begin
  delete from public.notes where profile_id = p_profile returning body into v_body;
  if v_body is null then return; end if;
  perform public.give_notice(p_profile, 'message', 'We removed your note',
    'We removed your note because it goes against the Porch rules.' || E'\n\nYour note:\n"' || left(v_body, 300) || '"'
      || E'\n\nIf you think this was a mistake, contact the Porch team.');
  perform public.audit('content.note_removed', p_profile, jsonb_build_object('reason', left(trim(coalesce(p_reason, '')), 500)));
end;
$$;
revoke all on function porch_private.remove_note(uuid, text) from public, anon, authenticated;
create or replace function public.owner_remove_note(p_profile uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  perform porch_private.remove_note(p_profile, 'Removed by the owner');
end;
$$;

-- ------------------------------------------------------------------ 2. removing from inside "See as them"
-- Kinds: post, comment, story, message, reaction (of p_profile, on message p_id), note (of p_profile).
-- False: the view has ended. The person never sees the view's reason, only the usual notice.
create or replace function public.owner_view_as_remove(p_session uuid, p_kind text, p_id bigint default null, p_profile uuid default null)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v public.owner_view_as_sessions;
  v_chat uuid;
begin
  if public.is_banned() then raise exception 'not_allowed'; end if;
  v := porch_private.owner_view_as_check(p_session);
  if v.id is null then return false; end if;
  if p_kind in ('message', 'reaction') then
    select chat_id into v_chat from public.messages where id = p_id;
    if v_chat is null
       or not exists (select 1 from public.chat_members where chat_id = v_chat and profile_id = v.target_profile)
       or not exists (select 1 from public.audit_log where action = 'account.view_as_chat'
                       and details->>'session' = v.id::text and details->>'chat' = v_chat::text) then
      raise exception 'not_allowed';
    end if;
  end if;
  if p_kind = 'message' then perform porch_private.remove_message(p_id, v.reason);
  elsif p_kind = 'reaction' then perform porch_private.remove_reaction(p_id, p_profile, v.reason);
  elsif p_kind = 'note' then perform porch_private.remove_note(p_profile, v.reason);
  elsif p_kind = 'post' then perform public.mod_remove_post(p_id, '');
  elsif p_kind = 'comment' then perform public.mod_remove_comment(p_id, '');
  elsif p_kind = 'story' then perform public.mod_remove_story(p_id, '');
  else raise exception 'bad_kind'; end if;
  perform public.audit('account.view_as_remove', v.target_profile,
    jsonb_build_object('session', v.id, 'kind', p_kind, 'id', p_id, 'reason', v.reason));
  return true;
end;
$$;

-- ------------------------------------------------------------------ 3. how active one person is
-- For the owner's own picture of who uses Porch: who to thank with coins, who could help as staff.
-- Numbers only: never whom they write to or what they say.
create or replace function public.owner_person_stats(p_profile uuid)
returns json language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  p public.profiles;
  v_today date := (now() at time zone 'Asia/Dhaka')::date;
  v_since date;       -- time in Porch is counted from this day for this person (at most 30 days back)
  v_days int;         -- of the last 7 days, how many could be counted
  v_on int; v_week bigint; v_level text;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  select * into p from public.profiles where id = p_profile;
  if p.id is null then raise exception 'not_found'; end if;
  v_since := greatest(v_today - 29, (p.created_at at time zone 'Asia/Dhaka')::date, coalesce((select min(day) from public.app_time), v_today));
  v_days := v_today - greatest(v_since, v_today - 6) + 1;
  select count(*) filter (where seconds >= 60), coalesce(sum(seconds), 0) into v_on, v_week
    from public.app_time where profile_id = p.id and day > v_today - 7;
  v_level := case
    when p.is_bot or p.is_page then null
    when v_on = 0 then 'quiet'
    when p.created_at > now() - interval '3 days' then 'new'
    when v_on >= v_days * 0.7 and v_week >= v_days * 1800 then 'very'
    when v_on >= v_days * 0.5 then 'active'
    else 'sometimes' end;
  return json_build_object(
    'level', v_level,
    'here', coalesce((select updated_at > now() - interval '75 seconds' from public.presence where user_id = p.id), false),
    'seen_at', (select updated_at from public.presence where user_id = p.id),
    'joined', p.created_at,
    'since', v_since,
    'today', coalesce((select seconds from public.app_time where profile_id = p.id and day = v_today), 0),
    'week', v_week,
    'month', (select coalesce(sum(seconds), 0) from public.app_time where profile_id = p.id and day > v_today - 30),
    'days_week', v_on,
    'days_month', (select count(*) from public.app_time where profile_id = p.id and day > v_today - 30 and seconds >= 60),
    -- 1 is the person with the most time this week; empty without any
    'rank', case when v_week > 0 and v_level is not null then 1 + (select count(*) from (
               select 1 from public.app_time a join public.profiles x on x.id = a.profile_id and not x.is_bot and not x.is_page
                where a.day > v_today - 7 group by a.profile_id having sum(a.seconds) > v_week) o) end,
    'by_day', (select json_agg(json_build_object('day', d::date, 'minutes', coalesce(a.seconds, 0) / 60) order by d)
                 from generate_series(v_today - 13, v_today, interval '1 day') d
                 left join public.app_time a on a.profile_id = p.id and a.day = d::date),
    'messages', (select count(*) from public.messages where sender_id = p.id and created_at > now() - interval '30 days' and kind <> 'system'),
    'chats', (select count(distinct chat_id) from public.messages where sender_id = p.id and created_at > now() - interval '30 days' and kind <> 'system'),
    'posts', (select count(*) from public.posts where author_id = p.id and created_at > now() - interval '30 days'),
    'comments', (select count(*) from public.comments where author_id = p.id and created_at > now() - interval '30 days'),
    'likes', (select count(*) from public.posts x join public.likes l on l.post_id = x.id
               where x.author_id = p.id and x.created_at > now() - interval '30 days'),
    'reports', (select count(*) from public.reports where reported_author = p.id),
    'coins', coalesce((select balance from public.coin_balances where profile_id = p.id), 0));
end;
$$;

-- ------------------------------------------------------------------ 4. who posts and comments the most
create or replace function public.owner_top_posters(p_days int default 7)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, posts bigint, comments bigint)
language plpgsql stable security definer set search_path = public, pg_temp as $$
#variable_conflict use_column
declare v_from timestamptz := now() - make_interval(days => least(greatest(coalesce(p_days, 7), 1), 30));
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, p.verified::text, sum(t.a)::bigint, sum(t.b)::bigint
      from (select author_id, 1 as a, 0 as b from public.posts where created_at > v_from
            union all select author_id, 0, 1 from public.comments where created_at > v_from) t
      join public.profiles p on p.id = t.author_id and not p.is_bot
     group by p.id order by count(*) desc, p.username limit 20;
end;
$$;

-- "Active this week" counted sign-ins, and most people stay signed in for months. Now: who really opened Porch.
create or replace function public.admin_overview()
returns json language plpgsql stable security definer set search_path = public, auth as $$
begin
  if not public.has_perm('stats.view') then raise exception 'not_allowed'; end if;
  return json_build_object(
    'accounts',          (select count(*) from auth.users),
    'new_accounts_7d',   (select count(*) from auth.users where created_at > now() - interval '7 days'),
    'active_7d',         (select count(distinct po.owner_id) from public.presence pr
                            join public.profiles p on p.id = pr.user_id and not p.is_bot and not p.is_page
                            join public.profile_owners po on po.profile_id = pr.user_id
                           where pr.updated_at > now() - interval '7 days'),
    'profiles',          (select count(*) from public.profiles where not is_bot and not is_page),
    'posts',             (select count(*) from public.posts),
    'posts_7d',          (select count(*) from public.posts where created_at > now() - interval '7 days'),
    'comments',          (select count(*) from public.comments),
    'groups',            (select count(*) from public.communities),
    'pages',             (select count(*) from public.profiles where is_page),
    'bots',              (select count(*) from public.profiles where is_bot),
    'open_reports',      (select count(*) from public.reports where not resolved),
    'pending_verification', (select count(*) from public.verification_requests where status = 'pending'),
    'pending_bots',      (select count(*) from public.bots where can_post = 'requested' or can_read = 'requested'),
    'banned',            (select count(*) from public.banned_accounts where until is null or until > now()),
    'staff',             (select count(*) from public.staff_roles)
  );
end;
$$;

-- ------------------------------------------------------------------ 5. who they chat with, in an investigation
create or replace function public.owner_account_activity(p_profile uuid, p_reason text)
returns json language plpgsql security definer set search_path = public, auth as $$
declare
  v_owner uuid := public.owner_of(p_profile);
  v_ids uuid[];
begin
  perform porch_private.require_owner_investigation(p_reason);
  if v_owner is null then raise exception 'not_found'; end if;
  perform public.audit('account.investigate_activity', p_profile, jsonb_build_object('reason', left(trim(p_reason), 500)));
  select array_agg(profile_id) into v_ids from public.profile_owners where owner_id = v_owner;
  return json_build_object(
    'account_created_at', (select created_at from auth.users where id = v_owner),
    'last_sign_in_at',    (select last_sign_in_at from auth.users where id = v_owner),
    'email',              (select email from auth.users where id = v_owner),
    'profiles', (select coalesce(json_agg(json_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name,
                                                            'is_main', po.is_main) order by po.is_main desc, p.username), '[]')
                   from public.profile_owners po join public.profiles p on p.id = po.profile_id where po.owner_id = v_owner),
    'messages_1d',  (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '1 day'),
    'messages_7d',  (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '7 days'),
    'messages_30d', (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '30 days'),
    'posts_30d',    (select count(*) from public.posts where author_id = any(v_ids) and created_at > now() - interval '30 days'),
    'comments_30d', (select count(*) from public.comments where author_id = any(v_ids) and created_at > now() - interval '30 days'),
    'friends',      (select count(*) from public.friendships where status = 'accepted' and (requester = any(v_ids) or addressee = any(v_ids))),
    'friend_requests_7d', (select count(*) from public.friendships where requester = any(v_ids) and created_at > now() - interval '7 days'),
    'chats',        (select count(distinct chat_id) from public.chat_members where profile_id = any(v_ids)),
    'reports_about', (select count(*) from public.reports where reported_author = any(v_ids)),
    'reports_made',  (select count(*) from public.reports where reporter = any(v_ids)),
    -- who they chat with most in the last 30 days (one-to-one): what they sent, and what came back
    'top_contacts', (select coalesce(json_agg(t order by t.sent desc, t.username), '[]') from (
        select other.id, other.username, other.display_name, other.avatar_url, other.verified::text as verified, sum(s.n)::bigint as sent, max(s.last) as last_at,
               (select count(*) from public.messages b where b.sender_id = other.id and b.created_at > now() - interval '30 days'
                   and b.chat_id = any(array_agg(s.chat_id))) as got
          from (select m.chat_id, count(*) as n, max(m.created_at) as last from public.messages m
                 where m.sender_id = any(v_ids) and m.created_at > now() - interval '30 days' and m.kind <> 'system' group by m.chat_id) s
          join public.chats c on c.id = s.chat_id and c.kind = 'direct'
          join public.chat_members cm on cm.chat_id = c.id and not (cm.profile_id = any(v_ids))
          join public.profiles other on other.id = cm.profile_id
         group by other.id
         order by sum(s.n) desc limit 10) t),
    'top_groups', (select coalesce(json_agg(t order by t.sent desc, t.id), '[]') from (
        select c.id, coalesce(nullif(c.name, ''), 'Group') as name, count(*) as sent, max(m.created_at) as last_at,
               (select count(*) from public.chat_members x where x.chat_id = c.id) as members
          from public.messages m join public.chats c on c.id = m.chat_id and c.kind = 'group'
         where m.sender_id = any(v_ids) and m.created_at > now() - interval '30 days' and m.kind <> 'system'
         group by c.id order by count(*) desc limit 5) t),
    -- messages a day for the last 14 days
    'messages_by_day', (select coalesce(json_agg(json_build_object('day', d::date, 'n',
          (select count(*) from public.messages where sender_id = any(v_ids) and created_at >= d and created_at < d + interval '1 day')) order by d), '[]')
        from generate_series(date_trunc('day', now()) - interval '13 days', date_trunc('day', now()), interval '1 day') d)
  );
end;
$$;

revoke all on function public.owner_remove_message(bigint, text), public.owner_remove_reaction(bigint, uuid, text),
  public.owner_remove_in_chat(bigint, uuid), public.owner_remove_note(uuid), public.owner_view_as_remove(uuid, text, bigint, uuid),
  public.owner_person_stats(uuid), public.owner_top_posters(int), public.owner_account_activity(uuid, text), public.admin_overview() from public, anon;
grant execute on function public.owner_remove_message(bigint, text), public.owner_remove_reaction(bigint, uuid, text),
  public.owner_remove_in_chat(bigint, uuid), public.owner_remove_note(uuid), public.owner_view_as_remove(uuid, text, bigint, uuid),
  public.owner_person_stats(uuid), public.owner_top_posters(int), public.owner_account_activity(uuid, text), public.admin_overview() to authenticated;
commit;
notify pgrst, 'reload schema';
