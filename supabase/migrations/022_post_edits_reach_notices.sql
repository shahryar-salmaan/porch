-- 022: edit posts, a "Show last" that really works in For You, and notices from the Porch team.
-- Safe to run more than once.
--
--  1. Authors can edit the text of their posts (like comments since update 008).
--     An edited post shows "Edited".
--  2. For You: a post or person set to "Show last" (reach 0.1) now always comes after
--     every normal post, instead of only being scored a little lower. 0 still hides.
--  3. Notices: a private message from the Porch team to one person. Removing someone's
--     post, comment or reported message now tells them, with the reason staff wrote.
--     Staff who may restrict people can also send a notice by hand. The person sees
--     "From Porch", never which staff member sent it.

-- ------------------------------------------------------------------ 1. post editing
alter table public.posts add column if not exists edited_at timestamptz;

-- Only the text can be changed, and only by the person (or page) who wrote it.
revoke update on public.posts from anon, authenticated;
grant update (body) on public.posts to authenticated;

drop policy if exists "edit own posts" on public.posts;
create policy "edit own posts" on public.posts for update to authenticated
  using (public.owns(author_id))
  with check (public.owns(author_id) and not public.is_banned() and not public.owner_banned(author_id)
              and not public.is_restricted(author_id, 'posts'));

-- Notes when the text was changed.
create or replace function public.posts_edit_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  if new.body is distinct from old.body then new.edited_at := now(); end if;
  return new;
end;
$$;
revoke execute on function public.posts_edit_guard() from public, anon, authenticated;
drop trigger if exists posts_edit_guard on public.posts;
create trigger posts_edit_guard before update on public.posts
  for each row execute function public.posts_edit_guard();

-- ------------------------------------------------------------------ 2. feeds (also return edited_at)
drop function if exists public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int);
create function public.feed_posts(p_tab text default 'for_you', p_before timestamptz default null,
                                  p_limit int default 20, p_author uuid default null,
                                  p_community uuid default null, p_post bigint default null, p_offset int default 0)
returns table (id bigint, body text, audience text, image_url text, created_at timestamptz, community_id uuid,
               author_id uuid, author_username text, author_name text, author_avatar text, author_verified text,
               author_is_bot boolean, author_is_page boolean,
               like_count bigint, comment_count bigint, repost_count bigint,
               liked_by_me boolean, reposted_by_me boolean, score double precision,
               my_reaction text, top_reactions text[], hidden_from_profile boolean, feeling text, location text,
               quote_of bigint, boost real, tagged jsonb, edited_at timestamptz)
language sql stable security invoker set search_path = public as $$
  with me as (select public.me() as id),
  base as (
    select po.*, a.username, a.display_name, a.avatar_url, a.verified, a.is_bot, a.is_page, a.reach,
           (select count(*) from public.likes l where l.post_id = po.id) as likes,
           (select count(*) from public.comments c where c.post_id = po.id) as comments,
           (select count(*) from public.reposts r where r.post_id = po.id) as reposts
      from public.posts po
      join public.profiles a on a.id = po.author_id
     where (p_before is null or po.created_at < p_before)
       and case
             when p_post is not null then po.id = p_post
             when p_community is not null then po.community_id = p_community
             -- a profile shows its own posts (unless hidden there) and posts it was tagged in
             when p_author is not null then po.community_id is null and (
                    (po.author_id = p_author and (not po.hidden_from_profile or po.author_id = (select id from me)))
                 or exists (select 1 from public.post_tags t where t.post_id = po.id and t.profile_id = p_author and t.status = 'accepted'))
             when p_tab = 'friends' then po.community_id is null
                  and (po.author_id = (select id from me)
                       or (public.are_friends((select id from me), po.author_id)
                           and exists (select 1 from public.follows f where f.follower = (select id from me)
                                         and f.followee = po.author_id and f.status = 'accepted')))
             when p_tab = 'following' then po.community_id is null
                  and (po.author_id = (select id from me)
                       or exists (select 1 from public.follows f where f.follower = (select id from me)
                                    and f.followee = po.author_id and f.status = 'accepted'))
             -- For you: the last 30 days, public groups included, not staff-hidden posts
             else po.created_at > now() - interval '30 days' and po.boost > 0 and a.reach > 0
                  and (po.community_id is null or (select privacy from public.communities c where c.id = po.community_id) = 'public')
           end
  )
  select b.id, b.body, b.audience, b.image_url, b.created_at, b.community_id,
         b.author_id, b.username, b.display_name, b.avatar_url, b.verified, b.is_bot, b.is_page,
         b.likes, b.comments, b.reposts,
         exists (select 1 from public.likes l where l.post_id = b.id and l.user_id = (select id from me)),
         exists (select 1 from public.reposts r where r.post_id = b.id and r.profile_id = (select id from me)),
         -- fresh and popular first: engagement, boosted by staff, fading with age
         case when p_tab = 'for_you' and p_post is null and p_author is null and p_community is null then
           -- "Show last" (a post or person set below 0.25) goes under everything else
           case when b.boost < 0.25 or b.reach < 0.25 then -1000000000 else 0 end
           + power(1 + b.likes + 2 * b.comments + 3 * b.reposts, 0.8) * greatest(b.boost, 0.25) * greatest(b.reach, 0.25)
             * case when b.author_id = (select id from me) then 0.5
                    when public.are_friends((select id from me), b.author_id) then 1.6
                    when exists (select 1 from public.follows f where f.follower = (select id from me) and f.followee = b.author_id) then 1.3
                    else 1 end
             / power(extract(epoch from (now() - b.created_at)) / 3600 + 2, 1.4)
         else extract(epoch from b.created_at) end,
         (select l.kind from public.likes l where l.post_id = b.id and l.user_id = (select id from me)),
         array(select l.kind from public.likes l where l.post_id = b.id group by l.kind order by count(*) desc limit 3),
         b.hidden_from_profile, b.feeling, b.location, b.quote_of, b.boost,
         coalesce((select jsonb_agg(jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name))
                     from public.post_tags t join public.profiles p on p.id = t.profile_id
                    where t.post_id = b.id and t.status = 'accepted'), '[]'::jsonb),
         b.edited_at
    from base b
   order by 19 desc
   offset greatest(coalesce(p_offset, 0), 0)
   limit least(greatest(coalesce(p_limit, 20), 1), 50);
$$;
revoke execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) from public, anon;
grant execute on function public.feed_posts(text, timestamptz, int, uuid, uuid, bigint, int) to authenticated;

-- ------------------------------------------------------------------ 3. notices
create table if not exists public.notices (
  id          bigint generated always as identity primary key,
  profile_id  uuid not null references public.profiles (id) on delete cascade,   -- who gets it
  kind        text not null default 'message'
              check (kind in ('message', 'post_removed', 'comment_removed', 'message_removed')),
  title       text not null check (char_length(title) between 1 and 120),
  body        text not null check (char_length(body) between 1 and 2000),
  link        text check (link is null or link ~ '^https://'),
  sent_by     uuid,   -- the staff account, kept for the audit; never shown to the person
  created_at  timestamptz not null default now()
);
create index if not exists notices_profile_idx on public.notices (profile_id, created_at desc);
alter table public.notices enable row level security;

drop policy if exists "people read their own notices" on public.notices;
create policy "people read their own notices" on public.notices for select to authenticated
  using (public.owns(profile_id));
revoke all on public.notices from anon, authenticated;
grant select (id, profile_id, kind, title, body, link, created_at) on public.notices to authenticated;

alter table public.notifications add column if not exists notice_id bigint
  references public.notices (id) on delete cascade;

alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin', 'tag', 'tag_request',
                  'broadcast', 'follow_request', 'follow_accept', 'comment_reply', 'comment_reaction', 'notice'));

-- Saves a notice and puts it in the person's notifications (which also sends the phone push).
create or replace function public.give_notice(p_profile uuid, p_kind text, p_title text, p_body text, p_link text default null)
returns bigint language plpgsql security definer set search_path = public as $$
declare v_id bigint;
begin
  if p_profile is null or not exists (select 1 from public.profiles where id = p_profile) then return null; end if;
  insert into public.notices (profile_id, kind, title, body, link, sent_by)
  values (p_profile, p_kind, left(p_title, 120), left(p_body, 2000), p_link, auth.uid())
  returning id into v_id;
  insert into public.notifications (user_id, actor_id, kind, notice_id)
  values (p_profile, p_profile, 'notice', v_id);
  return v_id;
end;
$$;
revoke all on function public.give_notice(uuid, text, text, text, text) from public, anon, authenticated;

-- The words for "we removed your ...".
create or replace function public.removal_notice(p_profile uuid, p_what text, p_text text, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_reason text := nullif(trim(coalesce(p_reason, '')), '');
  v_text text := nullif(trim(coalesce(p_text, '')), '');
begin
  perform public.give_notice(p_profile, p_what || '_removed',
    'We removed your ' || p_what,
    'We removed your ' || p_what || ' because it goes against the Porch rules.'
      || case when v_reason is not null then E'\n\nReason: ' || left(v_reason, 300) else '' end
      || case when v_text is not null then E'\n\nYour ' || p_what || E':\n"' || left(v_text, 300)
                || case when char_length(v_text) > 300 then '…' else '' end || '"' else '' end
      || E'\n\nIf you think this was a mistake, contact the Porch team.');
end;
$$;
revoke all on function public.removal_notice(uuid, text, text, text) from public, anon, authenticated;

-- Staff write to one person.
create or replace function public.send_notice(p_profile uuid, p_title text, p_body text, p_link text default null)
returns bigint language plpgsql security definer set search_path = public as $$
declare
  v_title text := trim(coalesce(p_title, ''));
  v_body text := trim(coalesce(p_body, ''));
  v_link text := nullif(trim(coalesce(p_link, '')), '');
  v_id bigint;
begin
  if not public.has_perm('users.restrict') then raise exception 'not_allowed'; end if;
  if v_title = '' or v_body = '' or char_length(v_title) > 120 or char_length(v_body) > 2000
     or (v_link is not null and v_link !~ '^https://') then
    raise exception 'bad_notice';
  end if;
  if not exists (select 1 from public.profiles where id = p_profile) then raise exception 'not found'; end if;
  v_id := public.give_notice(p_profile, 'message', v_title, v_body, v_link);
  perform public.audit('notice.sent', p_profile, jsonb_build_object('notice_id', v_id, 'title', left(v_title, 120)));
  return v_id;
end;
$$;
revoke execute on function public.send_notice(uuid, text, text, text) from public, anon;
grant execute on function public.send_notice(uuid, text, text, text) to authenticated;

-- Removing content now tells the author why.
create or replace function public.mod_remove_post(p_post bigint, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_author uuid; v_body text;
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  select author_id, body into v_author, v_body from public.posts where id = p_post;
  if v_author is null then return; end if;
  delete from public.posts where id = p_post;
  perform public.removal_notice(v_author, 'post', v_body, p_reason);
  perform public.audit('content.post_removed', v_author, jsonb_build_object('post_id', p_post, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.mod_remove_comment(p_comment bigint, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_author uuid; v_body text;
begin
  if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
  select author_id, body into v_author, v_body from public.comments where id = p_comment;
  if v_author is null then return; end if;
  delete from public.comments where id = p_comment;
  perform public.removal_notice(v_author, 'comment', v_body, p_reason);
  perform public.audit('content.comment_removed', v_author, jsonb_build_object('comment_id', p_comment, 'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;
revoke execute on function public.mod_remove_post(bigint, text), public.mod_remove_comment(bigint, text) from public, anon;
grant execute on function public.mod_remove_post(bigint, text), public.mod_remove_comment(bigint, text) to authenticated;

-- Close a report: 'dismiss' or 'remove' (removes the post, comment or message and tells its author).
create or replace function public.resolve_report(p_report bigint, p_action text, p_note text default '')
returns void language plpgsql security definer set search_path = public as $$
declare
  r public.reports;
  v_author uuid;
  v_text text;
begin
  if not public.has_perm('reports.resolve') then raise exception 'not_allowed'; end if;
  select * into r from public.reports where id = p_report;
  if r.id is null then raise exception 'not found'; end if;
  if p_action = 'remove' then
    if not public.has_perm('content.remove') then raise exception 'not_allowed'; end if;
    if r.post_id is not null then
      select author_id, body into v_author, v_text from public.posts where id = r.post_id;
      delete from public.posts where id = r.post_id;
      if v_author is not null then perform public.removal_notice(v_author, 'post', v_text, p_note); end if;
    elsif r.comment_id is not null then
      select author_id, body into v_author, v_text from public.comments where id = r.comment_id;
      delete from public.comments where id = r.comment_id;
      if v_author is not null then perform public.removal_notice(v_author, 'comment', v_text, p_note); end if;
    elsif r.message_id is not null then
      select sender_id, body into v_author, v_text from public.messages where id = r.message_id and deleted_at is null;
      update public.messages set deleted_at = now() where id = r.message_id;
      if v_author is not null then perform public.removal_notice(v_author, 'message', v_text, p_note); end if;
    end if;
  elsif p_action <> 'dismiss' then
    raise exception 'bad action';
  end if;
  -- Close every open report about the same thing.
  update public.reports
     set resolved = true, resolved_by = auth.uid(), resolved_at = now(),
         resolution = p_action || case when coalesce(p_note, '') <> '' then ': ' || left(p_note, 200) else '' end
   where id = p_report
      or (not resolved and ((r.post_id is not null and post_id = r.post_id)
                         or (r.comment_id is not null and comment_id = r.comment_id)
                         or (r.message_id is not null and message_id = r.message_id)));
  perform public.audit('report.' || p_action, r.reported_author,
                       jsonb_build_object('report_id', p_report, 'post_id', r.post_id, 'comment_id', r.comment_id,
                                          'message_id', r.message_id, 'note', left(coalesce(p_note, ''), 200)));
end;
$$;
revoke execute on function public.resolve_report(bigint, text, text) from public, anon;
grant execute on function public.resolve_report(bigint, text, text) to authenticated;
