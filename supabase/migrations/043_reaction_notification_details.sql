-- Record the emoji at the moment a comment or message reaction generates a notification.
begin;

alter table public.notifications add column if not exists reaction text;

create or replace function public.on_comment_reaction()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  target uuid;
  post bigint;
begin
  select author_id, post_id into target, post from public.comments where id = new.comment_id;
  if target is not null and target <> new.profile_id
    and not public.blocked_either(target, new.profile_id)
    and not (select is_bot from public.profiles where id = target)
    and public.notification_wanted(target, 'comment_reaction')
    and not exists (
      select from public.notifications
      where user_id = target and actor_id = new.profile_id and kind = 'comment_reaction'
        and post_id = post and not read
    ) then
    insert into public.notifications (user_id, actor_id, kind, post_id, reaction)
    values (target, new.profile_id, 'comment_reaction', post, new.emoji);
  end if;
  return null;
end;
$$;
revoke all on function public.on_comment_reaction() from public, anon, authenticated;

create or replace function public.notify_chat_reaction()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  target uuid;
  room uuid;
begin
  select m.sender_id, m.chat_id into target, room
    from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id and cm.profile_id = m.sender_id
    where m.id = new.message_id and m.deleted_at is null and m.id > cm.cleared_id
      and not cm.hidden and (cm.muted_until is null or cm.muted_until <= now())
      and exists (select from public.chat_members participant where participant.chat_id = m.chat_id
        and participant.profile_id = new.profile_id)
      and not exists (select from public.chat_members member where member.chat_id = m.chat_id and member.request_state <> 'open');
  if target is not null and target <> new.profile_id
    and not public.blocked_either(target, new.profile_id)
    and not (select is_bot from public.profiles where id = target)
    and public.notification_wanted(target, 'message_reaction')
    and not exists (
      select from public.notifications where kind = 'message_reaction' and user_id = target
        and actor_id = new.profile_id and chat_id = room and created_at > now() - interval '1 minute'
    ) then
    insert into public.notifications (user_id, actor_id, kind, chat_id, reaction)
    values (target, new.profile_id, 'message_reaction', room, new.emoji);
  end if;
  return new;
end;
$$;
revoke execute on function public.notify_chat_reaction() from public, anon;
grant execute on function public.notify_chat_reaction() to authenticated;

commit;
