begin;
-- This authorizes a request only. The source of truth stays in Supabase Auth.
create or replace function public.owner_signup_policy_request(p_action text)
returns boolean language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null or public.staff_role() is distinct from 'owner'
     or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_action = 'read' then return true; end if;
  if p_action is null or p_action not in ('require','skip','brand') then
    raise exception 'not_allowed';
  end if;
  if (auth.jwt()->>'aal') is distinct from 'aal2' or not exists (
    select 1 from jsonb_array_elements(auth.jwt()->'amr') f
    where f->>'method' in ('totp','mfa/totp')
      and to_timestamp((f->>'timestamp')::double precision)
        between now()-interval '10 minutes' and now()+interval '30 seconds'
  ) then raise exception 'recent_verification_required'; end if;
  perform public.audit('signup.policy_requested', null::uuid, jsonb_build_object('action', p_action));
  return true;
end;
$$;
revoke all on function public.owner_signup_policy_request(text) from public, anon;
grant execute on function public.owner_signup_policy_request(text) to authenticated;
commit;
