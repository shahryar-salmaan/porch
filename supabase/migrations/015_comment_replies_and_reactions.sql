-- ============================================================
-- 015: replies under a comment, and reactions on comments.
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- Safe to run more than once.
-- ============================================================

-- ------------------------------------------------------------------ 1. replies under a comment
-- A reply points at the comment it answers. Like Facebook, replies are one level deep:
-- answering a reply puts yours under the same first comment.
alter table public.comments add column if not exists reply_to bigint references public.comments (id) on delete cascade;
create index if not exists comments_reply_to_idx on public.comments (reply_to) where reply_to is not null;

create or replace function public.comments_reply_guard()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_post bigint; v_root bigint;
begin
  if new.reply_to is null then return new; end if;
  select post_id, reply_to into v_post, v_root from public.comments where id = new.reply_to;
  -- the comment must exist and be on the same post
  if v_post is null or v_post <> new.post_id then raise exception 'bad_reply'; end if;
  new.reply_to := coalesce(v_root, new.reply_to);
  return new;
end;
$$;
revoke all on function public.comments_reply_guard() from public, anon, authenticated;
drop trigger if exists comments_reply_guard on public.comments;
create trigger comments_reply_guard before insert on public.comments
  for each row execute function public.comments_reply_guard();

-- The person you answered hears about it (the post's author already gets "commented").
create or replace function public.on_comment_reply()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_to uuid;
begin
  if new.reply_to is null then return null; end if;
  select author_id into v_to from public.comments where id = new.reply_to;
  if v_to is not null and v_to <> public.post_author(new.post_id)
     and public.profile_can_see_post(v_to, new.post_id) then
    perform public.notify(v_to, new.author_id, 'comment_reply', new.post_id);
  end if;
  return null;
end;
$$;
revoke all on function public.on_comment_reply() from public, anon, authenticated;
drop trigger if exists notify_comment_reply on public.comments;
create trigger notify_comment_reply after insert on public.comments
  for each row execute function public.on_comment_reply();

-- ------------------------------------------------------------------ 2. reactions on comments
-- Can the person in use see this comment? (Its post, and nobody blocked.)
create or replace function public.can_see_comment(c bigint)
returns boolean language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from public.comments x
     where x.id = c and public.can_see_post(x.post_id)
       and (public.owns(x.author_id) or not public.blocked_either(public.me(), x.author_id)));
$$;
revoke all on function public.can_see_comment(bigint) from public, anon;
grant execute on function public.can_see_comment(bigint) to authenticated;

create table if not exists public.comment_reactions (
  comment_id bigint not null references public.comments (id) on delete cascade,
  profile_id uuid   not null references public.profiles (id) on delete cascade,
  emoji      text   not null check (emoji in ('love', 'haha', 'wow', 'sad', 'angry')),
  created_at timestamptz not null default now(),
  primary key (comment_id, profile_id)
);
create index if not exists comment_reactions_profile_idx on public.comment_reactions (profile_id);
alter table public.comment_reactions enable row level security;

drop policy if exists "see comment reactions" on public.comment_reactions;
create policy "see comment reactions" on public.comment_reactions for select to authenticated
  using (public.can_see_comment(comment_id));
drop policy if exists "react to comments as yourself" on public.comment_reactions;
create policy "react to comments as yourself" on public.comment_reactions for insert to authenticated
  with check (profile_id = public.me() and not public.is_banned() and public.can_see_comment(comment_id));
drop policy if exists "change your comment reaction" on public.comment_reactions;
create policy "change your comment reaction" on public.comment_reactions for update to authenticated
  using (profile_id = public.me()) with check (profile_id = public.me());
drop policy if exists "remove your comment reaction" on public.comment_reactions;
create policy "remove your comment reaction" on public.comment_reactions for delete to authenticated
  using (profile_id = public.me());

revoke all on public.comment_reactions from anon;
revoke update on public.comment_reactions from authenticated;
grant select, insert, delete on public.comment_reactions to authenticated;
grant update (emoji) on public.comment_reactions to authenticated;
grant select on public.comment_reactions to service_role;

-- The comment's author hears about a new reaction (once per person and comment).
create or replace function public.on_comment_reaction()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_to uuid; v_post bigint;
begin
  select author_id, post_id into v_to, v_post from public.comments where id = new.comment_id;
  if v_to is not null and not exists (
       select 1 from public.notifications
        where user_id = v_to and actor_id = new.profile_id and kind = 'comment_reaction' and post_id = v_post) then
    perform public.notify(v_to, new.profile_id, 'comment_reaction', v_post);
  end if;
  return null;
end;
$$;
revoke all on function public.on_comment_reaction() from public, anon, authenticated;
drop trigger if exists notify_comment_reaction on public.comment_reactions;
create trigger notify_comment_reaction after insert on public.comment_reactions
  for each row execute function public.on_comment_reaction();

-- ------------------------------------------------------------------ 3. the new notification kinds
alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin', 'tag', 'tag_request',
                  'broadcast', 'follow_request', 'follow_accept', 'comment_reply', 'comment_reaction'));

-- Replies follow the "Comments" switch, comment reactions the "Reactions" switch.
create or replace function public.notification_wanted(p_user uuid, p_kind text)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce((
    select case
      when p_kind in ('friend_request', 'friend_accept') then n.friend_requests
      when p_kind = 'mention' then n.mentions
      when p_kind in ('comment', 'comment_reply') then n.comments
      when p_kind in ('like', 'repost', 'comment_reaction') then n.reactions
      when p_kind = 'follow' then n.follows
      when p_kind = 'message' then n.messages
      when p_kind = 'group_message' then n.group_messages
      else n.account end
      from public.notification_prefs n where n.profile_id = p_user), true);
$$;
revoke execute on function public.notification_wanted(uuid, text) from public, anon, authenticated;

-- Live updates for reactions on comments (the apps listen for changes).
do $$ begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime')
     and not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and tablename = 'comment_reactions') then
    alter publication supabase_realtime add table public.comment_reactions;
  end if;
end $$;
