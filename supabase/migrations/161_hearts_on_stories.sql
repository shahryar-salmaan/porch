-- Porch 161: a heart or another reaction on a story comes as a notification, not as a message in the chat
-- (the owner's wish). Only words and emojis somebody types go to the chat. Safe to run more than once.
begin;

alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check check (kind in (
  'like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified', 'verify_declined', 'follow', 'relationship',
  'group_approved', 'page_admin', 'tag', 'tag_request', 'broadcast', 'follow_request', 'follow_accept', 'comment_reply', 'comment_reaction',
  'notice', 'message_reaction', 'story_reaction'));
-- Only a number, on purpose no link to the story: stories are deleted after a day, and "liked your story" stays in the list.
alter table public.notifications add column if not exists story_id bigint;

create or replace function public.notification_wanted(p_user uuid, p_kind text)
returns boolean language sql stable security definer set search_path = 'public' as $$
  select coalesce((
    select case
      when p_kind in ('friend_request', 'friend_accept') then n.friend_requests
      when p_kind = 'mention' then n.mentions
      when p_kind in ('comment', 'comment_reply') then n.comments
      when p_kind in ('like', 'repost', 'comment_reaction', 'message_reaction', 'story_reaction') then n.reactions
      when p_kind = 'follow' then n.follows
      when p_kind = 'message' then n.messages
      when p_kind = 'group_message' then n.group_messages
      else n.account end
      from public.notification_prefs n where n.profile_id = p_user), true);
$$;

/** One line per person and story: changing the reaction changes the line, taking it back takes it away. A super heart is told anew. */
create or replace function porch_private.on_story_reaction()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_to uuid; v_old bigint; v_was text;
begin
  -- (when the whole story is deleted its reactions go too: the notifications stay then)
  select profile_id into v_to from public.stories where id = coalesce(new.story_id, old.story_id);
  if v_to is null then return null; end if;
  if tg_op = 'DELETE' then
    delete from public.notifications where user_id = v_to and actor_id = old.profile_id and kind = 'story_reaction' and story_id = old.story_id;
    return null;
  end if;
  if tg_op = 'UPDATE' and new.emoji = old.emoji then return null; end if;
  if v_to = new.profile_id or public.blocked_either(v_to, new.profile_id)
     or (select is_bot from public.profiles where id = v_to) or not public.notification_wanted(v_to, 'story_reaction') then return null; end if;
  select id, reaction into v_old, v_was from public.notifications
   where user_id = v_to and actor_id = new.profile_id and kind = 'story_reaction' and story_id = new.story_id limit 1;
  if v_old is not null and (new.emoji <> '💖' or v_was = '💖') then
    update public.notifications set reaction = new.emoji where id = v_old;
    return null;
  end if;
  delete from public.notifications where id = v_old;
  insert into public.notifications (user_id, actor_id, kind, story_id, reaction) values (v_to, new.profile_id, 'story_reaction', new.story_id, new.emoji);
  return null;
end;
$$;
drop trigger if exists tell_story_reaction on public.story_reactions;
create trigger tell_story_reaction after insert or update or delete on public.story_reactions
  for each row execute function porch_private.on_story_reaction();
revoke all on function porch_private.on_story_reaction() from public, anon, authenticated;
notify pgrst, 'reload schema';

commit;
