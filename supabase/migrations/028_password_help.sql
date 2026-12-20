-- Authorize an owner-assisted recovery attempt. Issuance never replaces a password.
-- Supabase Auth controls expiry and consumes the recovery OTP. No code is stored here.
create or replace function public.staff_password_reset_target(p_profile uuid,p_reason text)
returns uuid language plpgsql security definer set search_path=public as $$
declare target uuid; main_profile uuid;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_reason,''))) not between 10 and 300 then raise exception 'reason_required'; end if;
  if (auth.jwt()->>'aal') is distinct from 'aal2' or not exists (
    select from jsonb_array_elements(auth.jwt()->'amr') factor
    where factor->>'method' in ('totp','mfa/totp')
      and to_timestamp((factor->>'timestamp')::double precision)
          between now()-interval '10 minutes' and now()+interval '30 seconds'
  ) then raise exception 'recent_verification_required'; end if;
  select owner_id into target from public.profile_owners where profile_id=p_profile;
  if target is null or target=auth.uid() or public.staff_role_of(p_profile) is not null
    or public.owner_banned(p_profile) then raise exception 'not_allowed'; end if;
  select profile_id into main_profile from public.profile_owners where owner_id=target and is_main;
  if main_profile is null then raise exception 'not_allowed'; end if;

  perform pg_advisory_xact_lock(hashtextextended(target::text,0));
  if exists(select from public.audit_log where action='account.recovery_requested' and target_owner=target
             and created_at>now()-interval '1 minute') then raise exception 'too_frequent'; end if;
  perform public.audit('account.recovery_requested',p_profile,jsonb_build_object('reason',trim(p_reason)));
  perform public.give_notice(main_profile,'message','Password help requested',
    'Porch support requested a recovery code. Your password has not changed. If you did not ask for help, contact Porch immediately.');
  return target;
end;
$$;
revoke execute on function public.staff_password_reset_target(uuid,text) from public,anon;
grant execute on function public.staff_password_reset_target(uuid,text) to authenticated;
