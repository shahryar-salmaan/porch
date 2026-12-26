-- 137: the answer to a verification request comes from Porch, not from the staff member who decided.
-- The notification carried the profile of whoever pressed the button, so their picture showed (26 Dec 2026).
-- A notification must have an actor, so it is now the person themselves: nobody learns who in the team decided.
-- Safe to run more than once.
begin;
set local lock_timeout = '5s';

create or replace function public.notify_from_porch(p_user uuid, p_kind text)
returns void language sql security definer set search_path = public, pg_temp as $$
  insert into public.notifications (user_id, actor_id, kind)
  select p.id, p.id, p_kind from public.profiles p
   where p.id = p_user and not p.is_bot and public.notification_wanted(p.id, p_kind)
$$;
revoke all on function public.notify_from_porch(uuid, text) from public, anon, authenticated;

create or replace function public.review_verification(p_request bigint, p_approve boolean, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare
  r public.verification_requests;
  v_self boolean;
  v_kind text;
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  select * into r from public.verification_requests where id = p_request and status = 'pending' for update;
  if r.id is null then raise exception 'not found'; end if;
  -- Nobody approves their own request, except the owner (there is nobody above them).
  v_self := public.owner_of(r.profile_id) = auth.uid() or public.owns(r.profile_id);
  if v_self and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  -- pretending to be the government does the most harm: the owner decides these
  if r.kind = 'government' and public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
  if r.kind = 'identity' then
    if public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
    -- an approval means the ID was really looked at
    if p_approve and not exists (select 1 from public.verification_id_views v where v.request_id = r.id and v.opened_by = auth.uid()) then
      raise exception 'id_not_opened';
    end if;
    if public.id_files_left(r.id_files) then raise exception 'id_not_deleted'; end if;
  end if;
  v_kind := case r.kind when 'person' then 'creator' else r.kind end;   -- the old kind: the blue badge is for creators
  update public.verification_requests
     set status = case when p_approve then 'approved' else 'declined' end,
         reviewed_at = now(), reviewed_by = auth.uid(), kind = case when p_approve then v_kind else kind end, id_files = '{}',
         decline_reason = case when p_approve then '' else left(coalesce(p_reason, ''), 300) end
   where id = p_request;
  delete from public.verification_id_views where request_id = r.id;
  if p_approve then
    update public.profiles set verified = v_kind where id = r.profile_id;
    perform public.mark_verified_checked(r.profile_id);
    perform public.notify_from_porch(r.profile_id, 'verified');
  else
    perform public.notify_from_porch(r.profile_id, 'verify_declined');
  end if;
  perform public.audit(case when p_approve then 'verification.approved' else 'verification.declined' end, r.profile_id,
                       jsonb_build_object('request_id', p_request, 'kind', v_kind, 'self', v_self,
                                          'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

-- the ones already sent
update public.notifications set actor_id = user_id
 where kind in ('verified', 'verify_declined') and actor_id <> user_id;

commit;
notify pgrst, 'reload schema';
