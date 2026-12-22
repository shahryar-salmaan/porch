-- 054: Clean up after a spam account in one step.
--
-- Banning an account stops it posting, but everything it already posted stayed
-- up, so after a spam attack staff had to remove each post by hand. This adds
-- one staff action that removes everything the account put out, from all of its
-- profiles: posts, comments, stories, notes, its chat messages (hidden for
-- everyone, unread by staff), follows and pending friend requests it sent.
--
-- Who can: staff with both users.ban and content.remove (owner and admins).
-- Never on yourself or on staff of your rank or higher. One line in the audit
-- log with the numbers. Safe to run more than once.

begin;

create or replace function public.admin_remove_account_content(p_profile uuid, p_reason text default '')
returns jsonb language plpgsql security definer set search_path = public as $$
declare
  v_owner uuid := public.owner_of(p_profile);
  v_profiles uuid[];
  v_posts int; v_comments int; v_stories int; v_notes int; v_messages int; v_follows int; v_requests int;
  v_result jsonb;
begin
  if not (public.has_perm('users.ban') and public.has_perm('content.remove')) then raise exception 'not_allowed'; end if;
  if v_owner is null or v_owner = auth.uid() then raise exception 'not_allowed'; end if;
  if public.staff_rank((select role from public.staff_roles where owner_id = v_owner)) >= public.staff_rank(public.staff_role()) then
    raise exception 'not_allowed';
  end if;

  -- Every profile this account owns (pages it only helps run are left alone).
  select array_agg(profile_id) into v_profiles from public.profile_owners where owner_id = v_owner;
  if v_profiles is null then return '{}'::jsonb; end if;

  delete from public.comments where author_id = any(v_profiles);
  get diagnostics v_comments = row_count;
  delete from public.posts where author_id = any(v_profiles);
  get diagnostics v_posts = row_count;
  delete from public.stories where profile_id = any(v_profiles);
  get diagnostics v_stories = row_count;
  delete from public.notes where profile_id = any(v_profiles);
  get diagnostics v_notes = row_count;
  -- Messages are hidden the same way as "unsend": nobody reads them to do this.
  update public.messages set deleted_at = now()
    where sender_id = any(v_profiles) and deleted_at is null and kind <> 'system';
  get diagnostics v_messages = row_count;
  delete from public.follows where follower = any(v_profiles);
  get diagnostics v_follows = row_count;
  delete from public.friendships where requester = any(v_profiles) and status = 'pending';
  get diagnostics v_requests = row_count;

  v_result := jsonb_build_object('posts', v_posts, 'comments', v_comments, 'stories', v_stories, 'notes', v_notes,
    'messages', v_messages, 'follows', v_follows, 'friend_requests', v_requests);
  perform public.audit('user.content_removed', p_profile,
    v_result || jsonb_build_object('reason', left(coalesce(p_reason, ''), 300)));
  return v_result;
end;
$$;
revoke execute on function public.admin_remove_account_content(uuid, text) from public, anon;
grant execute on function public.admin_remove_account_content(uuid, text) to authenticated;

commit;
