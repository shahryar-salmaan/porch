-- 025: stories. Safe to run more than once.
--
--  1. The stories row at the top of the feed only shows you and people you follow.
--     (Before, anyone's "Everyone" story showed up there. Public stories can still be
--     opened from the person's profile.)
--  2. Staff can remove a story. The person gets a "We removed your story" notice (update 022).
--  3. Replying or reacting to a story keeps a small copy of it on the message (picture,
--     text, colour), so the chat shows a proper story card instead of "Re your story …".
--     The database makes that copy itself from the real story, so it can't be faked.

-- ------------------------------------------------------------------ 1. the stories row
create or replace function public.story_tray()
returns setof public.stories language sql stable security invoker set search_path = public as $$
  select s.* from public.stories s
   where s.expires_at > now()
     and (s.profile_id = public.me()
          or exists (select 1 from public.follows f
                      where f.follower = public.me() and f.followee = s.profile_id and f.status = 'accepted'))
   order by s.created_at
   limit 300;
$$;
revoke execute on function public.story_tray() from public, anon;
grant execute on function public.story_tray() to authenticated;

-- ------------------------------------------------------------------ 2. staff removal
alter table public.notices drop constraint if exists notices_kind_check;
alter table public.notices add constraint notices_kind_check
  check (kind in ('message', 'post_removed', 'comment_removed', 'message_removed', 'story_removed'));

create or replace function public.mod_remove_story(p_story bigint, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_owner uuid; v_text text;
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  select profile_id, text_body into v_owner, v_text from public.stories where id = p_story;
  if v_owner is null then return; end if;
  delete from public.stories where id = p_story;
  perform public.removal_notice(v_owner, 'story', v_text, p_reason);
  perform public.audit('content.story_removed', v_owner, jsonb_build_object('story_id', p_story, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;
revoke execute on function public.mod_remove_story(bigint, text) from public, anon;
grant execute on function public.mod_remove_story(bigint, text) to authenticated;

-- ------------------------------------------------------------------ 3. story replies
alter table public.messages add column if not exists story_id bigint references public.stories (id) on delete set null;
alter table public.messages add column if not exists story_ref jsonb;

-- Fills story_ref from the real story; drops it when the story isn't the other person's
-- or the sender isn't allowed to see it.
create or replace function public.messages_story_ref()
returns trigger language plpgsql security definer set search_path = public as $$
declare s public.stories;
begin
  new.story_ref := null;
  if new.story_id is null then return new; end if;
  select * into s from public.stories where id = new.story_id;
  if s.id is null or s.profile_id = new.sender_id
     or not exists (select 1 from public.chat_members m where m.chat_id = new.chat_id and m.profile_id = s.profile_id)
     or public.blocked_either(new.sender_id, s.profile_id)
     or not public.can_see_private(new.sender_id, s.profile_id)
     or not (s.audience = 'everyone' or public.are_friends(new.sender_id, s.profile_id)) then
    new.story_id := null;
    return new;
  end if;
  new.story_ref := jsonb_build_object('id', s.id, 'owner', s.profile_id, 'image_url', s.image_url,
                                      'text', left(s.text_body, 120), 'bg', s.bg);
  return new;
end;
$$;
revoke execute on function public.messages_story_ref() from public, anon, authenticated;
drop trigger if exists messages_story_ref on public.messages;
create trigger messages_story_ref before insert on public.messages
  for each row execute function public.messages_story_ref();
