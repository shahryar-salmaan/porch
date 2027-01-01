begin;
-- 175: "Do not disturb" really is quiet. Until now it only showed a red dot.
--  * While it is on nothing is sent to the person's phones: no messages, no calls, no other notifications.
--    Everything still arrives and waits in the app.
--  * It can end by itself (notification_prefs.quiet_until, which only the person can read).
--  * Someone who calls and may see the status is told; for everybody else it is as if nobody answered,
--    so a call never gives away a status that is hidden.
-- Safe to run again.
set local lock_timeout = '2s';
alter table public.notification_prefs add column if not exists quiet_until timestamptz;

create or replace function porch_private.quiet(p uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select coalesce((select p1.status = 'dnd' from public.profiles p1 where p1.id = p), false)
     and coalesce((select n.quiet_until is null or n.quiet_until > now() from public.notification_prefs n where n.profile_id = p), true);
$$;
revoke all on function porch_private.quiet(uuid) from public, anon, authenticated;

-- Your status, and for "Do not disturb" when it ends (null: until you turn it off).
create or replace function public.set_status(p_status text, p_until timestamptz default null)
returns void language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare v_me uuid := public.me();
begin
  if v_me is null then raise exception 'not_allowed'; end if;
  if p_status is null or p_status not in ('auto', 'dnd', 'playing', 'away', 'invisible') then raise exception 'bad_status'; end if;
  update public.profiles set status = p_status where id = v_me and status is distinct from p_status;
  insert into public.notification_prefs (profile_id, quiet_until)
  values (v_me, case when p_status = 'dnd' and p_until > now() then least(p_until, now() + interval '31 days') end)
  on conflict (profile_id) do update set quiet_until = excluded.quiet_until;
end;
$$;
revoke all on function public.set_status(text, timestamptz) from public, anon;
grant execute on function public.set_status(text, timestamptz) to authenticated;

-- The phones of the account behind a profile (125). Null when nothing should be sent, now also while they don't want to be disturbed.
create or replace function public.push_phones(p_profile uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object(
           'prefs', (select to_jsonb(np) from public.notification_prefs np where np.profile_id = p_profile),
           'phones', coalesce((select jsonb_agg(d.token) from public.push_devices d where d.owner_id = po.owner_id), '[]'::jsonb))
    from public.profile_owners po
   where po.profile_id = p_profile
     and not porch_private.quiet(p_profile)
     and not exists (select from public.account_settings s
                      where s.owner_id = po.owner_id and s.active_profile is not null and s.active_profile <> p_profile)
     and not exists (select from public.banned_accounts b
                      where b.owner_id = po.owner_id and (b.until is null or b.until > now()))
   limit 1
$$;
revoke all on function public.push_phones(uuid) from public, anon, authenticated;

-- An open Porch doesn't ring either (140).
create or replace function public.call_rings(p_chat uuid, p_who uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = p_who and request_state = 'open' and (muted_until is null or muted_until <= now()))
     and not exists (select 1 from public.ignored_chats where chat_id = p_chat and profile_id = p_who)
     and not porch_private.quiet(p_who);
$$;
revoke all on function public.call_rings(uuid, uuid) from public, anon, authenticated;

-- start_call: one line more, right after "doesn't take calls".
do $do$
declare d text := replace(pg_get_functiondef('public.start_call(uuid)'::regprocedure), chr(13), '');
        k text := 'and not calls) then raise exception ''call_off''; end if;';
begin
  if position('quiet' in d) = 0 then
    if position(k in d) = 0 then raise exception 'migration 175: start_call looks different'; end if;
    execute replace(d, k, k || E'\n  if porch_private.quiet(v_other) and public.can_see_status(v_other) then raise exception ''call_off'' using hint = ''dnd''; end if;');
  end if;
end $do$;
revoke all on function public.start_call(uuid) from public, anon;
grant execute on function public.start_call(uuid) to authenticated;
notify pgrst, 'reload schema';
commit;
