-- 028: the owner can help someone who forgot their password.
--
-- Porch can't send emails yet, so "Forgot password" emails may never arrive.
-- Instead, the person contacts the owner, and the owner presses "Reset
-- password" in the admin page. The account-help Edge Function then sets a
-- temporary password (only the server can do that) and shows it to the owner
-- once, to pass on. Every reset:
--   - is owner-only and needs a written reason,
--   - is logged with audit(...),
--   - tells the person in their notifications,
--   - makes the app ask the person to choose a new password at next sign-in.
-- Safe to run more than once.

create table if not exists public.password_resets (
  account_id  uuid primary key references auth.users (id) on delete cascade,
  created_at  timestamptz not null default now()
);
alter table public.password_resets enable row level security;
drop policy if exists "people see their own reset" on public.password_resets;
create policy "people see their own reset" on public.password_resets for select to authenticated
  using (account_id = auth.uid());
revoke all on public.password_resets from anon, authenticated;
grant select on public.password_resets to authenticated;

-- Called by the account-help function with the owner's own login. Checks,
-- logs and flags; returns the account to reset. It cannot change a password itself.
create or replace function public.staff_password_reset_target(p_profile uuid, p_reason text)
returns uuid language plpgsql security definer set search_path = public as $$
declare v_acct uuid; v_main uuid;
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_reason, ''))) < 5 then raise exception 'reason_required'; end if;
  select owner_id into v_acct from public.profile_owners where profile_id = p_profile;
  if v_acct is null then raise exception 'not_found'; end if;
  insert into public.password_resets (account_id) values (v_acct)
  on conflict (account_id) do update set created_at = now();
  perform public.audit('account.password_reset', p_profile, jsonb_build_object('reason', left(trim(p_reason), 300)));
  select profile_id into v_main from public.profile_owners where owner_id = v_acct order by is_main desc limit 1;
  perform public.give_notice(v_main, 'message', 'Your password was reset',
    'Porch support set a temporary password for your account because you asked for help. '
    || 'Choose a new password now. If you didn''t ask for this, contact Porch right away.');
  return v_acct;
end;
$$;
revoke execute on function public.staff_password_reset_target(uuid, text) from public, anon;
grant execute on function public.staff_password_reset_target(uuid, text) to authenticated;

-- The person chose a new password: stop asking.
create or replace function public.password_changed()
returns void language sql security definer set search_path = public as $$
  delete from public.password_resets where account_id = auth.uid();
$$;
revoke execute on function public.password_changed() from public, anon;
grant execute on function public.password_changed() to authenticated;
