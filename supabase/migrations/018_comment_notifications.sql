-- 018: notifications for replies and reactions on comments that reach the right person.
-- Safe to run more than once.
--
-- Before this:
--  * Replies are kept under the thread's first comment, so in a back-and-forth the
--    person you answered (named with @ in the reply) only got a "mentioned you" notice,
--    and only the first time on each post.
--  * A reply to the post author's own comment only told them "commented on your post".
--  * A reaction on a comment was told only once per person and post, ever.
-- Now:
--  * A reply tells "replied to your comment" to the thread's first commenter and to
--    everyone the reply names with @ (who can see the post), each time.
--  * The post author gets that instead of "commented" when the reply is to them.
--  * A new reaction is told again once the earlier notice for it has been read.

-- Who hears "replied to your comment" for a reply: the thread starter and the people
-- named in it, never the person replying, and only people who can see the post.
create or replace function public.comment_reply_targets(p_reply_to bigint, p_body text, p_author uuid, p_post bigint)
returns setof uuid language sql stable security definer set search_path = public as $$
  select distinct t.id from (
    select author_id as id from public.comments where id = p_reply_to
    union
    select p.id from public.profiles p where p.username in (select public.mentioned_usernames(p_body))
  ) t
  where p_reply_to is not null and t.id is not null and t.id <> p_author
    and public.profile_can_see_post(t.id, p_post);
$$;
revoke all on function public.comment_reply_targets(bigint, text, uuid, bigint) from public, anon, authenticated;

create or replace function public.on_comment_reply()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_to uuid;
begin
  if new.reply_to is null then return null; end if;
  for v_to in select public.comment_reply_targets(new.reply_to, new.body, new.author_id, new.post_id) loop
    perform public.notify(v_to, new.author_id, 'comment_reply', new.post_id);
  end loop;
  return null;
end;
$$;
revoke all on function public.on_comment_reply() from public, anon, authenticated;

-- "Commented on your post", unless the post's author already hears "replied to your comment".
create or replace function public.on_comment_added()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_owner uuid := public.post_author(new.post_id);
begin
  if new.reply_to is null or not exists (
       select 1 from public.comment_reply_targets(new.reply_to, new.body, new.author_id, new.post_id) t where t = v_owner) then
    perform public.notify(v_owner, new.author_id, 'comment', new.post_id);
  end if;
  return new;
end;
$$;
revoke all on function public.on_comment_added() from public, anon, authenticated;

-- Mentions in comments are still recorded; in a reply the people named hear
-- "replied to your comment" (above) instead of a second "mentioned you".
create or replace function public.on_comment_mentions()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_user uuid;
  v_post_author uuid := public.post_author(new.post_id);
begin
  for v_user in
    select p.id from public.profiles p
     where p.username in (select public.mentioned_usernames(new.body))
       and p.id <> new.author_id
       and public.profile_can_see_post(p.id, new.post_id)
  loop
    insert into public.mentions (mentioned, author, comment_id) values (v_user, new.author_id, new.id) on conflict do nothing;
    -- the post's author already gets a "commented" notification
    if v_user <> v_post_author and new.reply_to is null then
      perform public.notify(v_user, new.author_id, 'mention', new.post_id);
    end if;
  end loop;
  return null;
end;
$$;
revoke all on function public.on_comment_mentions() from public, anon, authenticated;

-- A reaction on your comment: told again once you've read the earlier notice for that post
-- (so changing a reaction back and forth doesn't pile up notices).
create or replace function public.on_comment_reaction()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_to uuid; v_post bigint;
begin
  select author_id, post_id into v_to, v_post from public.comments where id = new.comment_id;
  if v_to is not null and not exists (
       select 1 from public.notifications
        where user_id = v_to and actor_id = new.profile_id and kind = 'comment_reaction'
          and post_id = v_post and not read) then
    perform public.notify(v_to, new.profile_id, 'comment_reaction', v_post);
  end if;
  return null;
end;
$$;
revoke all on function public.on_comment_reaction() from public, anon, authenticated;
