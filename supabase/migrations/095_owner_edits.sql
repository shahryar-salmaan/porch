-- 095: the owner can correct anything public: a post, a comment, a profile or page, a group.
-- Safe to run more than once.
--
-- Only the owner role, never admins, moderators or support. Every edit needs a written reason, is
-- saved in the audit log with the old text, and the person is told what was changed and why, so
-- nobody finds words under their name that they didn't write without knowing it.
-- A post's earlier text stays in its edit history, marked as changed by Porch.
-- Posts the owner can't see (friends-only, only me...) stay out of reach unless reported, and
-- private chats are not touched by this at all.

alter table public.post_edits add column if not exists by_porch boolean not null default false;

-- The checks every owner edit starts with. Gives back the reason, tidied.
create or replace function porch_private.require_owner_edit(p_reason text)
returns text language plpgsql stable security definer set search_path = public as $$
declare v text := trim(coalesce(p_reason, ''));
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if char_length(v) < 3 then raise exception 'reason_needed' using hint = 'Write why you are changing this.'; end if;
  return left(v, 300);
end;
$$;
revoke all on function porch_private.require_owner_edit(text) from public, anon, authenticated;

create or replace function porch_private.tell_edited(p_profile uuid, p_what text, p_change text, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if p_profile is null or public.owns(p_profile) then return; end if;     -- your own things: nobody to tell
  perform public.give_notice(p_profile, 'message', 'Porch edited your ' || p_what,
    'The Porch team changed your ' || p_what || '. ' || p_change || E'\n\nReason: ' || p_reason
      || E'\n\nIf you think this was a mistake, contact the Porch team.');
end;
$$;
revoke all on function porch_private.tell_edited(uuid, text, text, text) from public, anon, authenticated;

create or replace function public.owner_edit_post(p_post bigint, p_body text, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare v_reason text := porch_private.require_owner_edit(p_reason); r public.posts; v_body text := trim(coalesce(p_body, ''));
begin
  select * into r from public.posts where id = p_post for update;
  if r.id is null or not public.can_see_post(p_post) then raise exception 'not_allowed'; end if;
  if v_body = '' and r.image_url is null then raise exception 'empty_post' using hint = 'Write something, or remove the post.'; end if;
  if v_body is not distinct from r.body then return; end if;
  update public.posts set body = v_body where id = p_post;
  update public.post_edits set by_porch = true where id = (select max(id) from public.post_edits where post_id = p_post);
  perform porch_private.tell_edited(r.author_id, 'post', 'It now says: "' || left(v_body, 300) || '"', v_reason);
  perform public.audit('content.post_edited', r.author_id, jsonb_build_object('post_id', p_post, 'before', left(r.body, 500), 'reason', v_reason));
end;
$$;

create or replace function public.owner_edit_comment(p_comment bigint, p_body text, p_reason text)
returns void language plpgsql security definer set search_path = public as $$
declare v_reason text := porch_private.require_owner_edit(p_reason); r public.comments; v_body text := trim(coalesce(p_body, ''));
begin
  select * into r from public.comments where id = p_comment for update;
  if r.id is null or not public.can_see_post(r.post_id) then raise exception 'not_allowed'; end if;
  if v_body is not distinct from r.body then return; end if;
  update public.comments set body = v_body where id = p_comment;
  perform porch_private.tell_edited(r.author_id, 'comment', 'It now says: "' || left(v_body, 300) || '"', v_reason);
  perform public.audit('content.comment_edited', r.author_id, jsonb_build_object('comment_id', p_comment, 'before', left(r.body, 500), 'reason', v_reason));
end;
$$;

-- A person's or page's name, username and bio, and taking away a bad photo or cover. Null leaves a thing as it is.
create or replace function public.owner_edit_profile(p_profile uuid, p_reason text, p_name text default null, p_username text default null,
                                                     p_bio text default null, p_remove_photo boolean default false, p_remove_cover boolean default false)
returns void language plpgsql security definer set search_path = public as $$
declare v_reason text := porch_private.require_owner_edit(p_reason); r public.profiles; v public.profiles; v_done text[] := '{}';
begin
  select * into r from public.profiles where id = p_profile for update;
  if r.id is null then raise exception 'not_allowed'; end if;
  v := r;
  v.display_name := coalesce(trim(p_name), r.display_name);
  v.username := coalesce(lower(trim(p_username)), r.username);
  v.bio := coalesce(trim(p_bio), r.bio);
  if v.username <> r.username and exists (select 1 from public.profiles where username = v.username) then raise exception 'username_taken'; end if;
  if p_remove_photo then v.avatar_url := null; end if;
  if p_remove_cover then v.cover_url := null; end if;
  if v.display_name <> r.display_name then v_done := v_done || ('name (now ' || v.display_name || ')'); end if;
  if v.username <> r.username then v_done := v_done || ('username (now @' || v.username || ')'); end if;
  if v.bio <> r.bio then v_done := v_done || 'bio'::text; end if;
  if v.avatar_url is distinct from r.avatar_url then v_done := v_done || 'photo (removed)'::text; end if;
  if v.cover_url is distinct from r.cover_url then v_done := v_done || 'cover (removed)'::text; end if;
  if cardinality(v_done) = 0 then return; end if;
  update public.profiles set display_name = v.display_name, username = v.username, bio = v.bio,
         avatar_url = v.avatar_url, cover_url = v.cover_url where id = p_profile;
  perform porch_private.tell_edited(p_profile, case when r.is_page then 'page' else 'profile' end,
    'Changed: ' || array_to_string(v_done, ', ') || '.', v_reason);
  perform public.audit('profile.edited', p_profile, jsonb_build_object('changed', array_to_string(v_done, ', '), 'reason', v_reason,
    'before', jsonb_build_object('name', r.display_name, 'username', r.username, 'bio', r.bio)));
end;
$$;

create or replace function public.owner_edit_group(p_group uuid, p_reason text, p_name text default null, p_description text default null,
                                                   p_rules text default null, p_remove_cover boolean default false)
returns void language plpgsql security definer set search_path = public as $$
declare v_reason text := porch_private.require_owner_edit(p_reason); r public.communities; a uuid;
begin
  select * into r from public.communities where id = p_group for update;
  if r.id is null then raise exception 'not_allowed'; end if;
  update public.communities set name = coalesce(trim(p_name), name), description = coalesce(trim(p_description), description),
         rules = coalesce(trim(p_rules), rules), cover_url = case when p_remove_cover then null else cover_url end
   where id = p_group;
  for a in select profile_id from public.community_members where community_id = p_group and role = 'admin' and status = 'member' loop
    perform porch_private.tell_edited(a, 'group', 'The group is ' || r.name || '.', v_reason);
  end loop;
  perform public.audit('group.edited', r.created_by, jsonb_build_object('group', r.name, 'reason', v_reason,
    'before', jsonb_build_object('name', r.name, 'description', r.description, 'rules', left(r.rules, 500))));
end;
$$;

revoke all on function public.owner_edit_post(bigint, text, text), public.owner_edit_comment(bigint, text, text),
  public.owner_edit_profile(uuid, text, text, text, text, boolean, boolean),
  public.owner_edit_group(uuid, text, text, text, text, boolean) from public, anon;
grant execute on function public.owner_edit_post(bigint, text, text), public.owner_edit_comment(bigint, text, text),
  public.owner_edit_profile(uuid, text, text, text, text, boolean, boolean),
  public.owner_edit_group(uuid, text, text, text, text, boolean) to authenticated;
