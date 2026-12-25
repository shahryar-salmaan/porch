-- 127: two kinds of verification, and a recheck of everyone who has a badge.
--
--  * The blue badge (creator, business) is for creators and businesses with a link that shows it.
--  * The ID badge ('identity', not blue) is for anyone who proves who they are with an official ID.
--    The pictures are in a private bucket. Only the OWNER role can open them, with a fresh code, for ten
--    minutes, and each opening is in the audit log. A request can't be decided until its pictures are
--    deleted, so an ID is never kept after the decision.
--  * verified_list / recheck_verified: staff go through everyone with a badge and keep or remove it.
--    Someone who changes their name afterwards comes back to the top of the list.
-- 'person' is the old blue badge that anyone could ask for: nobody gets a new one.
-- Safe to run more than once.

alter table public.profiles drop constraint if exists profiles_verified_check;
alter table public.profiles add constraint profiles_verified_check
  check (verified in ('person', 'creator', 'business', 'official', 'identity'));
alter table public.verification_requests drop constraint if exists verification_requests_kind_check;
alter table public.verification_requests add constraint verification_requests_kind_check
  check (kind in ('person', 'creator', 'business', 'identity'));
alter table public.verification_requests add column if not exists id_files text[] not null default '{}';
-- requests are made only through request_verification
revoke insert, update, delete on public.verification_requests from anon, authenticated;

-- ------------------------------------------------------------------ the private pictures
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('verification-ids', 'verification-ids', false, 6291456, array['image/jpeg'])
on conflict (id) do update set public = false, file_size_limit = excluded.file_size_limit, allowed_mime_types = excluded.allowed_mime_types;

-- Who opened which picture, and when. Nobody reads this table directly.
create table if not exists public.verification_id_views (
  path      text not null,
  opened_by uuid not null,
  request_id bigint,          -- null: a leftover being deleted
  opened_at timestamptz not null default now(),
  primary key (path, opened_by)
);
alter table public.verification_id_views enable row level security;
revoke all on public.verification_id_views from anon, authenticated;

create or replace function public.id_upload_ok(p_name text)
returns boolean language sql stable security definer set search_path = public as $$
  select p_name ~ '^[0-9a-f-]{36}/[0-9a-f-]{36}[.]jpg$'
     and split_part(p_name, '/', 1) = public.me()::text
     and not public.is_banned()
     and exists (select 1 from public.profiles where id = public.me() and not is_bot and not is_page)
     and not exists (select 1 from public.verification_requests where profile_id = public.me() and status = 'pending')
     and (select count(*) from storage.objects o where o.bucket_id = 'verification-ids' and o.name like public.me()::text || '/%') < 6;
$$;

-- The owner opened this one in the last ten minutes (open_verification_id, with a code).
create or replace function public.owner_opened_id(p_name text)
returns boolean language sql stable security definer set search_path = public as $$
  select coalesce(public.staff_role() = 'owner', false) and not public.is_banned()
     and exists (select 1 from public.verification_id_views v
                  where v.path = p_name and v.opened_by = auth.uid() and v.opened_at > now() - interval '10 minutes');
$$;
revoke execute on function public.id_upload_ok(text), public.owner_opened_id(text) from public, anon;
grant execute on function public.id_upload_ok(text), public.owner_opened_id(text) to authenticated;

drop policy if exists "send own id picture" on storage.objects;
create policy "send own id picture" on storage.objects for insert to authenticated
  with check (bucket_id = 'verification-ids' and public.id_upload_ok(name));
-- (deleting through the storage service also needs to see the file)
drop policy if exists "see own id picture" on storage.objects;
create policy "see own id picture" on storage.objects for select to authenticated
  using (bucket_id = 'verification-ids' and public.owns_folder(name));
drop policy if exists "delete own id picture" on storage.objects;
create policy "delete own id picture" on storage.objects for delete to authenticated
  using (bucket_id = 'verification-ids' and public.owns_folder(name));
drop policy if exists "owner opens id picture" on storage.objects;
create policy "owner opens id picture" on storage.objects for select to authenticated
  using (bucket_id = 'verification-ids' and public.owner_opened_id(name));
drop policy if exists "owner deletes id picture" on storage.objects;
create policy "owner deletes id picture" on storage.objects for delete to authenticated
  using (bucket_id = 'verification-ids' and public.owner_opened_id(name));

-- ------------------------------------------------------------------ asking
drop function if exists public.request_verification(text, text, text);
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
  if p_kind is null or p_kind not in ('creator', 'business', 'identity') then raise exception 'bad_kind'; end if;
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

create or replace function public.id_files_left(p_files text[])
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from storage.objects where bucket_id = 'verification-ids' and name = any (p_files));
$$;
revoke all on function public.id_files_left(text[]) from public, anon, authenticated;

-- Take your own waiting request back (the app deletes the pictures first).
create or replace function public.cancel_verification()
returns void language plpgsql security definer set search_path = public as $$
declare r public.verification_requests;
begin
  select * into r from public.verification_requests where profile_id = public.me() and status = 'pending' for update;
  if r.id is null then return; end if;
  if public.id_files_left(r.id_files) then raise exception 'id_not_deleted'; end if;
  delete from public.verification_requests where id = r.id;
end;
$$;

-- ------------------------------------------------------------------ deciding
-- The owner opens the ID pictures of one waiting request: a code from the last ten minutes, and it is logged.
create or replace function public.open_verification_id(p_request bigint)
returns text[] language plpgsql security definer set search_path = public as $$
declare r public.verification_requests; v_files text[];
begin
  perform porch_private.require_owner_investigation('checking an ID they sent');
  if public.is_banned() then raise exception 'not_allowed'; end if;
  select * into r from public.verification_requests where id = p_request and status = 'pending' and kind = 'identity';
  if r.id is null then raise exception 'not found'; end if;
  select coalesce(array_agg(f order by n), '{}') into v_files from unnest(r.id_files) with ordinality x(f, n)
   where exists (select 1 from storage.objects o where o.bucket_id = 'verification-ids' and o.name = f);
  insert into public.verification_id_views (path, opened_by, request_id)
  select f, auth.uid(), r.id from unnest(v_files) f
  on conflict (path, opened_by) do update set opened_at = now(), request_id = excluded.request_id;
  perform public.audit('verification.id_opened', r.profile_id, jsonb_build_object('request_id', r.id, 'pictures', cardinality(v_files)));
  return v_files;
end;
$$;

-- Pictures that belong to no waiting request (a request that never got sent, a deleted account): the owner's
-- app deletes them when the Verification page opens.
create or replace function public.verification_id_leftovers()
returns text[] language plpgsql security definer set search_path = public as $$
declare v_files text[];
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  select coalesce(array_agg(o.name), '{}') into v_files from storage.objects o
   where o.bucket_id = 'verification-ids' and o.created_at < now() - interval '1 hour'
     and not exists (select 1 from public.verification_requests v where v.status = 'pending' and o.name = any (v.id_files));
  if cardinality(v_files) > 0 then
    insert into public.verification_id_views (path, opened_by) select f, auth.uid() from unnest(v_files) f
    on conflict (path, opened_by) do update set opened_at = now(), request_id = null;
    perform public.audit('verification.id_cleanup', null, jsonb_build_object('pictures', cardinality(v_files)));
  end if;
  delete from public.verification_id_views where opened_at < now() - interval '30 days';
  return v_files;
end;
$$;

-- Who has been looked at in the recheck, and the name they had then.
create table if not exists public.verification_checks (
  profile_id uuid primary key references public.profiles (id) on delete cascade,
  name       text not null,
  checked_by uuid,
  checked_at timestamptz not null default now()
);
alter table public.verification_checks enable row level security;
revoke all on public.verification_checks from anon, authenticated;

create or replace function public.mark_verified_checked(p_profile uuid)
returns void language sql security definer set search_path = public as $$
  insert into public.verification_checks (profile_id, name, checked_by)
  select id, display_name, auth.uid() from public.profiles where id = p_profile
  on conflict (profile_id) do update set name = excluded.name, checked_by = excluded.checked_by, checked_at = now();
$$;
revoke all on function public.mark_verified_checked(uuid) from public, anon, authenticated;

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
  if p_kind is not null and p_kind not in ('person', 'creator', 'business', 'official', 'identity') then raise exception 'bad_kind'; end if;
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

-- ------------------------------------------------------------------ the recheck
create or replace function public.verified_list()
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_page boolean, followers bigint, posts bigint,
               joined timestamptz, note text, link text, given_at timestamptz, checked_at timestamptz, old_name text, is_mine boolean)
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
     where p.verified is not null
     order by (c.name is not distinct from p.display_name), p.username
     limit 1000;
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
      || E'\n\nThe blue badge is for creators, public figures and businesses. If that''s you, apply again with a link that shows it.'
      || E'\n\nWant to show that you''re really you? Apply for the ID badge with an official ID.'
      || E'\n\nBoth are in Settings, under Verification.');
  perform public.audit('verification.removed', p_profile, jsonb_build_object('kind', v_old, 'reason', v_reason));
end;
$$;

revoke execute on function public.request_verification(text, text, text, text[]), public.cancel_verification(),
  public.open_verification_id(bigint), public.verification_id_leftovers(), public.review_verification(bigint, boolean, text),
  public.set_verified(uuid, text), public.verified_list(), public.recheck_verified(uuid, boolean, text) from public, anon;
grant execute on function public.request_verification(text, text, text, text[]), public.cancel_verification(),
  public.open_verification_id(bigint), public.verification_id_leftovers(), public.review_verification(bigint, boolean, text),
  public.set_verified(uuid, text), public.verified_list(), public.recheck_verified(uuid, boolean, text) to authenticated;
notify pgrst, 'reload schema';
