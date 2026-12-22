-- 086: who can comment on a post, like Facebook: everyone (default), friends, or nobody ("off").
-- The author can always comment. Comments already there stay; only new ones are stopped.
-- Changed only through set_post_comments (the author, not banned). Safe to run more than once.
-- (Pinned comments and the pinned profile post already exist: migration 048, set_pin.)

alter table public.posts add column if not exists who_can_comment text not null default 'everyone';
alter table public.posts drop constraint if exists posts_who_can_comment_check;
alter table public.posts add constraint posts_who_can_comment_check
  check (who_can_comment in ('everyone', 'friends', 'off'));
-- an early copy of this file added its own pins, which duplicated 048: removed
drop function if exists public.pin_comment(bigint, bigint);
drop function if exists public.pin_post(bigint, boolean);
drop index if exists public.posts_pinned_idx;
alter table public.posts drop column if exists pinned_comment;
alter table public.posts drop column if exists pinned_at;

-- readable like the rest of a post (row security still decides which posts)
grant select (who_can_comment) on public.posts to authenticated;

-- ------------------------------------------------------------------ 1. who can comment
create or replace function public.comment_allowed(p_post bigint, p_author uuid)
returns boolean language sql stable security definer set search_path = public as $$
  select case p.who_can_comment
           when 'everyone' then true
           when 'friends' then p.author_id = p_author or public.are_friends(p.author_id, p_author)
           else p.author_id = p_author
         end
    from public.posts p where p.id = p_post
$$;
revoke execute on function public.comment_allowed(bigint, uuid) from public, anon;
grant execute on function public.comment_allowed(bigint, uuid) to authenticated;

drop policy if exists "comments follow the post's setting" on public.comments;
create policy "comments follow the post's setting" on public.comments as restrictive for insert to authenticated
  with check (public.comment_allowed(post_id, author_id));

create or replace function public.set_post_comments(p_post bigint, p_who text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if p_who not in ('everyone', 'friends', 'off') then raise exception 'bad_choice'; end if;
  if public.is_banned() then raise exception 'not_allowed'; end if;
  update public.posts set who_can_comment = p_who where id = p_post and public.owns(author_id);
  if not found then raise exception 'not_allowed'; end if;
end;
$$;
revoke execute on function public.set_post_comments(bigint, text) from public, anon;
grant execute on function public.set_post_comments(bigint, text) to authenticated;
