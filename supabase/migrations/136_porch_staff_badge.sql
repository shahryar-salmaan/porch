-- 136: the "Porch Staff" badge (the Porch logo in orange).
-- Only the OWNER role gives it or takes it away, only to a profile of someone in the staff team, one profile per account.
-- It goes away by itself when they leave the team. It isn't on the recheck list: the staff role is the proof.
-- The ID badge can also be given by hand, without a request: by the OWNER role only, who has checked the ID another way.
-- Safe to run more than once.
begin;
set local lock_timeout = '5s';
alter table public.profiles drop constraint if exists profiles_verified_check;
alter table public.profiles add constraint profiles_verified_check
  check (verified in ('person', 'creator', 'figure', 'business', 'media', 'organization', 'government', 'official', 'identity', 'staff'));

create or replace function public.set_verified(p_profile uuid, p_kind text)
returns void language plpgsql security definer set search_path = public as $$
declare v_old text := (select verified from public.profiles where id = p_profile);
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  if p_kind = 'identity' and v_old is distinct from 'identity' then
    if public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
    if exists (select 1 from public.profiles where id = p_profile and (is_bot or is_page)) then raise exception 'badge_people_only'; end if;
    -- they sent an ID here: that request must be decided, which also deletes its pictures
    if exists (select 1 from public.verification_requests where profile_id = p_profile and kind = 'identity' and status = 'pending') then raise exception 'badge_id_waiting'; end if;
  end if;
  if p_kind = 'government' and v_old is distinct from 'government' and public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
  if 'staff' in (coalesce(p_kind, ''), coalesce(v_old, '')) and public.staff_role() is distinct from 'owner' then raise exception 'owner_only'; end if;
  if p_kind is not null and p_kind not in ('person', 'creator', 'figure', 'business', 'media', 'organization', 'government', 'official', 'identity', 'staff') then raise exception 'bad_kind'; end if;
  if (public.owner_of(p_profile) = auth.uid() or public.owns(p_profile)) and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  if p_kind = 'person' and v_old is distinct from 'person' then raise exception 'bad_kind'; end if;   -- the old badge is given no more
  if p_kind = 'staff' then
    if exists (select 1 from public.profiles where id = p_profile and (is_bot or is_page))
       or not exists (select 1 from public.staff_roles s join public.profile_owners o on o.owner_id = s.owner_id where o.profile_id = p_profile) then
      raise exception 'badge_needs_role';
    end if;
    -- one profile only: the badge on two would hint that they are the same person
    if exists (select 1 from public.profile_owners a join public.profile_owners b on b.owner_id = a.owner_id and b.profile_id <> a.profile_id
                 join public.profiles p on p.id = b.profile_id and p.verified = 'staff' where a.profile_id = p_profile) then
      raise exception 'badge_on_another';
    end if;
  end if;
  update public.profiles set verified = p_kind where id = p_profile;
  if p_kind is null then delete from public.verification_checks where profile_id = p_profile;
  else perform public.mark_verified_checked(p_profile); end if;
  perform public.audit('verification.set', p_profile, jsonb_build_object('from', v_old, 'to', p_kind));
end;
$$;
revoke all on function public.set_verified(uuid, text) from public, anon;
grant execute on function public.set_verified(uuid, text) to authenticated;

-- leaving the team, in whatever way
create or replace function public.staff_badge_ends() returns trigger language plpgsql security definer set search_path = public as $$
begin
  delete from public.verification_checks c using public.profiles p, public.profile_owners o
   where o.owner_id = old.owner_id and p.id = o.profile_id and p.verified = 'staff' and c.profile_id = p.id;
  update public.profiles p set verified = null from public.profile_owners o
   where o.owner_id = old.owner_id and p.id = o.profile_id and p.verified = 'staff';
  return null;
end;
$$;
revoke all on function public.staff_badge_ends() from public, anon, authenticated;
drop trigger if exists staff_badge_ends on public.staff_roles;
create trigger staff_badge_ends after delete on public.staff_roles for each row execute function public.staff_badge_ends();

create or replace function public.verified_list()
returns table(id uuid, username text, display_name text, avatar_url text, verified text, is_page boolean, followers bigint, posts bigint, joined timestamptz, note text, link text, given_at timestamptz, checked_at timestamptz, old_name text, is_mine boolean)
language plpgsql stable security definer set search_path = public as $$
#variable_conflict use_column
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, p.verified::text, p.is_page,
           (select count(*) from public.follows f where f.followee = p.id),
           (select count(*) from public.posts x where x.author_id = p.id),
           p.created_at, r.note, r.link, r.reviewed_at,
           case when c.name = p.display_name then c.checked_at end,
           case when c.name <> p.display_name then c.name end,
           (public.owner_of(p.id) = auth.uid() or public.owns(p.id))
      from public.profiles p
      left join public.verification_checks c on c.profile_id = p.id
      left join lateral (select v.note, v.link, v.reviewed_at from public.verification_requests v
                          where v.profile_id = p.id and v.status = 'approved' order by v.reviewed_at desc nulls last limit 1) r on true
     where p.verified is not null and p.verified <> 'staff'
     order by (c.name is not distinct from p.display_name), p.username
     limit 1000;
end;
$$;
revoke all on function public.verified_list() from public, anon;
grant execute on function public.verified_list() to authenticated;

create or replace function public.recheck_verified(p_profile uuid, p_keep boolean, p_reason text default '')
returns void language plpgsql security definer set search_path = public as $$
declare v_old text; v_reason text := left(trim(coalesce(p_reason, '')), 300);
begin
  if not public.has_perm('verification.review') then raise exception 'not_allowed'; end if;
  if (public.owner_of(p_profile) = auth.uid() or public.owns(p_profile)) and public.staff_role() <> 'owner' then
    raise exception 'cannot_review_own';
  end if;
  select verified into v_old from public.profiles where id = p_profile for update;
  if v_old is null or v_old = 'staff' then return; end if;   -- someone else already removed it; the staff badge is the owner's to change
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
revoke all on function public.recheck_verified(uuid, boolean, text) from public, anon;
grant execute on function public.recheck_verified(uuid, boolean, text) to authenticated;
commit;
notify pgrst, 'reload schema';
