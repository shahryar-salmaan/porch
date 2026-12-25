-- 129: more verified badges: public figure, news or media, organization (charity, school, club) and government.
-- They are asked for with a link, like creator and business. Only the OWNER role can give the government badge.
-- Safe to run more than once.
begin;
set local lock_timeout = '5s';
alter table public.profiles drop constraint if exists profiles_verified_check;
alter table public.profiles add constraint profiles_verified_check
  check (verified in ('person', 'creator', 'figure', 'business', 'media', 'organization', 'government', 'official', 'identity'));
alter table public.verification_requests drop constraint if exists verification_requests_kind_check;
alter table public.verification_requests add constraint verification_requests_kind_check
  check (kind in ('person', 'creator', 'figure', 'business', 'media', 'organization', 'government', 'identity'));

create or replace function public.request_verification(p_kind text, p_note text, p_link text default '', p_files text[] default '{}')
returns bigint language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_id bigint;
  v_link text := trim(coalesce(p_link, ''));
  v_has text;
  v_files text[] := coalesce(p_files, '{}');
begin
  if v_me is null then raise exception 'not signed in'; end if;
  if public.is_banned() then raise exception 'banned'; end if;
  if (select is_bot from public.profiles where id = v_me) then raise exception 'not_allowed'; end if;
  select verified into v_has from public.profiles where id = v_me;
  -- someone with the ID badge can still ask for the blue one
  if v_has is not null and (v_has <> 'identity' or p_kind = 'identity') then raise exception 'already_verified'; end if;
  if p_kind = 'person' then raise exception 'use_id_badge'; end if;   -- an old app
  if p_kind is null or p_kind not in ('creator', 'figure', 'business', 'media', 'organization', 'government', 'identity') then raise exception 'bad_kind'; end if;
  if exists (select 1 from public.verification_requests where profile_id = v_me and status = 'pending') then
    raise exception 'pending';
  end if;
  if exists (select 1 from public.verification_requests
              where profile_id = v_me and kind = p_kind and status = 'declined' and reviewed_at > now() - interval '1 day') then
    raise exception 'too_soon';
  end if;
  if p_kind = 'identity' then
    if (select is_page from public.profiles where id = v_me) then raise exception 'not_allowed'; end if;
    v_link := '';
    if cardinality(v_files) not between 1 and 2 or cardinality(v_files) <> (select count(distinct f) from unnest(v_files) f)
       or exists (select 1 from unnest(v_files) f
                   where split_part(f, '/', 1) <> v_me::text
                      or not exists (select 1 from storage.objects o where o.bucket_id = 'verification-ids' and o.name = f)) then
      raise exception 'id_needed';
    end if;
  else
    v_files := '{}';
    if char_length(trim(coalesce(p_note, ''))) < 10 then raise exception 'note_required'; end if;
    if v_link = '' then raise exception 'link_required'; end if;
    if v_link !~* '^https?://[^\s]+\.[^\s]+' then raise exception 'bad_link'; end if;
  end if;
  insert into public.verification_requests (profile_id, kind, note, link, id_files)
  values (v_me, p_kind, left(trim(coalesce(p_note, '')), 500), left(v_link, 300), v_files)
  returning id into v_id;
  return v_id;
end;
$$;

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
    perform public.notify(r.profile_id, public.me(), 'verified', null);
  else
    perform public.notify(r.profile_id, public.me(), 'verify_declined', null);
  end if;
  perform public.audit(case when p_approve then 'verification.approved' else 'verification.declined' end, r.profile_id,
                       jsonb_build_object('request_id', p_request, 'kind', v_kind, 'self', v_self,
                                          'reason', left(coalesce(p_reason, ''), 300)));
end;
$$;

create or replace function public.set_verified(p_profile uuid, p_kind text)
returns void language plpgsql security definer set search_path = public as $$
declare v_old text := (select verified from public.profiles where id = p_profile);
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  if p_kind = 'identity' and v_old is distinct from 'identity' then raise exception 'id_not_opened'; end if;   -- only by checking an ID
  if p_kind = 'government' and v_old is distinct from 'government' and public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
  if p_kind is not null and p_kind not in ('person', 'creator', 'figure', 'business', 'media', 'organization', 'government', 'official', 'identity') then raise exception 'bad_kind'; end if;
  if (public.owner_of(p_profile) = auth.uid() or public.owns(p_profile)) and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  if p_kind = 'person' and v_old is distinct from 'person' then raise exception 'bad_kind'; end if;   -- the old badge is given no more
  update public.profiles set verified = p_kind where id = p_profile;
  if p_kind is null then delete from public.verification_checks where profile_id = p_profile;
  else perform public.mark_verified_checked(p_profile); end if;
  perform public.audit('verification.set', p_profile, jsonb_build_object('from', v_old, 'to', p_kind));
end;
$$;

create or replace function public.recheck_verified(p_profile uuid, p_keep boolean, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_old text; v_reason text := left(trim(coalesce(p_reason, '')), 300);
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  if (public.owner_of(p_profile) = auth.uid() or public.owns(p_profile)) and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  select verified into v_old from public.profiles where id = p_profile for update;
  if v_old is null then return; end if;   -- someone else already removed it
  if p_keep then
    perform public.mark_verified_checked(p_profile);
    perform public.audit('verification.kept', p_profile, jsonb_build_object('kind', v_old));
    return;
  end if;
  update public.profiles set verified = null where id = p_profile;
  delete from public.verification_checks where profile_id = p_profile;
  perform public.give_notice(p_profile, 'message', 'Your verified badge was removed',
    'We rechecked every verified badge, and yours doesn''t fit what the badge is for.'
      || case when v_reason <> '' then E'\n\nReason: ' || v_reason else '' end
      || E'\n\nThere are badges for creators, public figures, businesses, news, organizations and government. If one fits you, apply again with a link that shows it.'
      || E'\n\nWant to show that you''re really you? Apply for the ID badge with an official ID.'
      || E'\n\nBoth are in Settings, under Verification.');
  perform public.audit('verification.removed', p_profile, jsonb_build_object('kind', v_old, 'reason', v_reason));
end;
$$;

revoke execute on function public.request_verification(text, text, text, text[]), public.review_verification(bigint, boolean, text),
  public.set_verified(uuid, text), public.recheck_verified(uuid, boolean, text) from public, anon;
grant execute on function public.request_verification(text, text, text, text[]), public.review_verification(bigint, boolean, text),
  public.set_verified(uuid, text), public.recheck_verified(uuid, boolean, text) to authenticated;
commit;
notify pgrst, 'reload schema';
