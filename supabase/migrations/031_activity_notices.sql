-- Keep internal moderation notes private. Only describe the affected features.
create or replace function public.set_restrictions(p_profile uuid, p_messages boolean, p_comments boolean, p_posts boolean,
                                                    p_days int default null, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_perm('users.restrict') then raise exception 'not_allowed'; end if;
  if public.owns(p_profile) then raise exception 'cannot_restrict_self'; end if;
  if public.staff_rank(public.staff_role_of(p_profile)) >= public.staff_rank(public.staff_role()) then raise exception 'not_allowed'; end if;
  if not (p_messages or p_comments or p_posts) then
    delete from public.restrictions where profile_id = p_profile;
  else
    insert into public.restrictions (profile_id, no_messages, no_comments, no_posts, until, reason, set_by)
    values (p_profile, p_messages, p_comments, p_posts,
            case when p_days is null then null else now() + make_interval(days => p_days) end, left(coalesce(p_reason, ''), 300), public.me())
    on conflict (profile_id) do update set no_messages = excluded.no_messages, no_comments = excluded.no_comments,
      no_posts = excluded.no_posts, until = excluded.until, reason = excluded.reason, set_by = excluded.set_by, created_at = now();
  end if;
  if p_messages or p_comments or p_posts then
    perform public.give_notice(p_profile,'message','Account restrictions',
      'Restricted features: '||concat_ws(', ',case when p_messages then 'messages' end,
        case when p_comments then 'comments' end,case when p_posts then 'posts' end)||
      case when p_days is null then '. Until lifted.' else '. Duration in days: '||p_days||'.' end);
  elsif found then
    perform public.give_notice(p_profile,'message','Restrictions lifted','Your account restrictions have been lifted.');
  end if;
  perform public.audit('user.restrict', p_profile,
    jsonb_build_object('messages', p_messages, 'comments', p_comments, 'posts', p_posts, 'days', p_days, 'reason', p_reason));
end;
$$;
revoke execute on function public.set_restrictions(uuid,boolean,boolean,boolean,int,text) from public,anon;
grant execute on function public.set_restrictions(uuid,boolean,boolean,boolean,int,text) to authenticated;
alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin', 'tag', 'tag_request',
                  'broadcast', 'follow_request', 'follow_accept', 'comment_reply', 'comment_reaction', 'notice','message_reaction'));
create or replace function public.notification_wanted(p_user uuid, p_kind text)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce((
    select case
      when p_kind in ('friend_request', 'friend_accept') then n.friend_requests
      when p_kind = 'mention' then n.mentions
      when p_kind in ('comment', 'comment_reply') then n.comments
      when p_kind in ('like', 'repost', 'comment_reaction', 'message_reaction') then n.reactions
      when p_kind = 'follow' then n.follows
      when p_kind = 'message' then n.messages
      when p_kind = 'group_message' then n.group_messages
      else n.account end
      from public.notification_prefs n where n.profile_id = p_user), true);
$$;
revoke execute on function public.notification_wanted(uuid, text) from public, anon, authenticated;

-- Never include message contents. Respect blocks, notification preferences and muted chats.
create or replace function public.notify_chat_reaction()
returns trigger language plpgsql security definer set search_path=public as $$
declare target uuid; room uuid;
begin
  select m.sender_id,m.chat_id into target,room from public.messages m
    join public.chat_members cm on cm.chat_id=m.chat_id and cm.profile_id=m.sender_id
    where m.id=new.message_id and m.deleted_at is null and m.id>cm.cleared_id
      and not cm.hidden and (cm.muted_until is null or cm.muted_until<=now())
      and exists(select from public.chat_members participant where participant.chat_id=m.chat_id
        and participant.profile_id=new.profile_id)
      and not exists(select from public.chat_members member where member.chat_id=m.chat_id and member.request_state<>'open');
  if target is not null and not exists(
    select from public.notifications where kind='message_reaction' and user_id=target
      and actor_id=new.profile_id and chat_id=room and created_at>now()-interval '1 minute'
  ) then
    perform public.notify(target,new.profile_id,'message_reaction',null,room);
  end if;
  return new;
end;
$$;
revoke execute on function public.notify_chat_reaction() from public,anon;
grant execute on function public.notify_chat_reaction() to authenticated;
drop trigger if exists notify_chat_reaction on public.message_reactions;
create trigger notify_chat_reaction after insert on public.message_reactions
 for each row execute function public.notify_chat_reaction();

create or replace function public.messages_after_insert()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_kind text;
  v_user uuid;
begin
  update public.chats set last_message_at = new.created_at where id = new.chat_id returning kind into v_kind;
  update public.chat_members set last_read_id = new.id where chat_id = new.chat_id and profile_id = new.sender_id;
  update public.chat_members set hidden = false where chat_id = new.chat_id and hidden;
  if v_kind = 'group' and new.kind = 'text' and new.sender_id is not null and new.body ~ '@[A-Za-z0-9]' then
    for v_user in
      select m.profile_id from public.chat_members m
      join public.profiles p on p.id = m.profile_id
      where m.chat_id = new.chat_id
        and m.profile_id <> new.sender_id
        and (p.username in (select public.mentioned_usernames(new.body))
          or 'everyone' in (select public.mentioned_usernames(new.body)))
    loop
      insert into public.mentions (mentioned, author, message_id) values (v_user, new.sender_id, new.id) on conflict do nothing;
      perform public.notify(v_user, new.sender_id, 'mention', null, new.chat_id);
    end loop;
  end if;
  return null;
end;
$$;
revoke execute on function public.messages_after_insert() from public,anon;
grant execute on function public.messages_after_insert() to authenticated;
grant select(message_id,mentioned) on public.mentions to service_role;
