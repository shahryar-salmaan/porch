-- 102: the owner's read-only view becomes the whole app, opened as that person sees it.
-- The apps send the view's id with every request ("x-porch-view"). Before the request runs, the
-- database checks the view (owner, two-step sign-in, own view, not ended) and then, for that one
-- request only, answers as the viewed profile inside a READ ONLY transaction: PostgreSQL itself
-- refuses every change, also inside functions. A request with a bad or ended view is refused, so it
-- can never run as the owner by mistake. Requests without the header are untouched.
-- To switch it off: alter role authenticator reset pgrst.db_pre_request; notify pgrst, 'reload config';
-- Safe to re-run.

-- The view, if it may be used right now. Only looks: owner_view_as_touch keeps it alive and logs its end.
create or replace function porch_private.owner_view_live(p_session uuid)
returns public.owner_view_as_sessions language sql stable security definer set search_path = public, pg_temp as $$
  select s from public.owner_view_as_sessions s
   where s.id = p_session and s.actor_account = auth.uid() and s.ended_at is null
     and s.last_active_at > now() - interval '20 minutes' and s.started_at > now() - interval '2 hours'
     and public.staff_role() = 'owner' and auth.jwt()->>'aal' = 'aal2'
$$;
revoke all on function porch_private.owner_view_live(uuid) from public, anon, authenticated;

create or replace function public.porch_before_request()
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_header text := nullif(current_setting('request.headers', true), '')::json->>'x-porch-view';
  v public.owner_view_as_sessions;
  v_account uuid;
begin
  if v_header is null then return; end if;   -- everybody, always, except the owner's view
  v := porch_private.owner_view_live(v_header::uuid);
  if v.id is null then raise exception 'view_as_ended'; end if;
  -- their sign-ins (devices, addresses) are not part of the view
  if coalesce(current_setting('request.path', true), '') ~ '/(my_sessions|graphql)$' then raise exception 'view_as_private'; end if;
  v_account := public.owner_of(v.target_profile);
  if v_account is null then raise exception 'not_allowed'; end if;
  perform set_config('porch.view_as', v.id::text, true),
          set_config('porch.view_profile', v.target_profile::text, true),
          set_config('request.jwt.claim.sub', v_account::text, true),
          set_config('request.jwt.claims', json_build_object('sub', v_account, 'role', 'authenticated', 'aal', 'aal1')::text, true),
          set_config('transaction_read_only', 'on', true);   -- can't be undone within the request
end;
$$;
revoke all on function public.porch_before_request() from public;
grant execute on function public.porch_before_request() to anon, authenticated, service_role;

-- The profile in use: during a view, the viewed one (not whichever that account used last).
create or replace function public.me()
returns uuid language sql stable security definer set search_path = public as $$
  select coalesce(
    (select v.id from (select nullif(current_setting('porch.view_profile', true), '')::uuid as id) v
      where v.id is not null and public.owns(v.id)),
    (select a.active_profile from public.account_settings a
      where a.owner_id = auth.uid() and a.active_profile is not null and public.owns(a.active_profile)),
    (select profile_id from public.profile_owners where owner_id = auth.uid() and is_main)
  );
$$;

-- Start: as before (reason, code, log), and tells the app whose account to load.
create or replace function public.owner_view_as_start(p_profile uuid, p_reason text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_reason text := left(trim(coalesce(p_reason, '')), 500);
  v_account uuid := public.owner_of(p_profile);
  v_session uuid;
begin
  perform porch_private.require_owner_investigation(v_reason);
  if v_account is null or v_account = auth.uid() then raise exception 'not_allowed'; end if;
  insert into public.owner_view_as_sessions (actor_account, target_profile, reason)
  values (auth.uid(), p_profile, v_reason) returning id into v_session;
  perform public.audit('account.view_as_enter', p_profile,
    jsonb_build_object('session', v_session, 'mode', 'read_only', 'reason', v_reason));
  return jsonb_build_object('session_id', v_session, 'account_id', v_account);
end;
$$;

-- Opening a chat in the view is logged. Its messages can't be read before that (see the policy below).
create or replace function public.owner_view_as_open_chat(p_session uuid, p_chat uuid)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
declare v public.owner_view_as_sessions := porch_private.owner_view_as_check(p_session);
begin
  if v.id is null then return false; end if;
  if not exists (select 1 from public.chat_members where profile_id = v.target_profile and chat_id = p_chat) then
    raise exception 'not_allowed';
  end if;
  if not exists (select 1 from public.audit_log where action = 'account.view_as_chat'
                  and details->>'session' = v.id::text and details->>'chat' = p_chat::text) then
    perform public.audit('account.view_as_chat', v.target_profile,
      jsonb_build_object('session', v.id, 'chat', p_chat, 'reason', v.reason));
  end if;
  return true;
end;
$$;
revoke all on function public.owner_view_as_open_chat(uuid, uuid) from public, anon;
grant execute on function public.owner_view_as_open_chat(uuid, uuid) to authenticated;

-- The chats opened (and logged) in the view this request belongs to; nothing outside a view.
create or replace function public.view_as_open_chats()
returns uuid[] language sql stable security definer set search_path = public, pg_temp as $$
  select coalesce(array_agg((details->>'chat')::uuid), '{}') from public.audit_log
   where action = 'account.view_as_chat' and nullif(current_setting('porch.view_as', true), '') is not null
     and details->>'session' = current_setting('porch.view_as', true)
$$;
revoke all on function public.view_as_open_chats() from public, anon;
grant execute on function public.view_as_open_chats() to authenticated;

drop policy if exists "a view reads only chats it logged" on public.messages;
create policy "a view reads only chats it logged" on public.messages as restrictive for select to authenticated
  using ((select coalesce(current_setting('porch.view_as', true), '') = '')
         or chat_id = any ((select public.view_as_open_chats())::uuid[]));

-- The privacy page promises that staff can't read these, so the view can't either.
do $$ declare t text; begin
  foreach t in array array['mini_notes','mini_tasks','mini_events','mini_streaks','mini_streak_logs',
                           'wallet_accounts','wallet_entries','wallet_categories'] loop
    execute format('drop policy if exists "never in the owner''s view" on public.%I', t);
    execute format('create policy "never in the owner''s view" on public.%I as restrictive for select to authenticated
                    using ((select coalesce(current_setting(''porch.view_as'', true), '''') = ''''))', t);
  end loop;
end $$;

-- Photos and voice messages of a chat that was opened (and logged) in the owner's running view.
-- Files are asked for with the owner's own sign-in, so this looks the view up itself.
create or replace function public.owner_viewing_file(p_name text)
returns boolean language plpgsql stable security definer set search_path = public, pg_temp as $$
declare v_chat text := split_part(p_name, '/', 2);
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then return false; end if;
  return exists (select 1 from public.owner_view_as_sessions s
                   join public.audit_log l on l.action = 'account.view_as_chat' and l.details->>'session' = s.id::text and l.details->>'chat' = v_chat
                   join public.chat_members cm on cm.chat_id::text = v_chat and cm.profile_id = s.target_profile
                  where s.actor_account = auth.uid() and (porch_private.owner_view_live(s.id)).id is not null)
     and exists (select 1 from public.messages m
                  where m.chat_id::text = v_chat and m.deleted_at is null and (m.expires_at is null or m.expires_at > now())
                    and (m.image_url = 'chat-media/' || p_name or m.audio_url = 'chat-media/' || p_name
                      or m.additional_image_urls @> array['chat-media/' || p_name]));
end;
$$;
revoke all on function public.owner_viewing_file(text) from public, anon;
grant execute on function public.owner_viewing_file(text) to authenticated;
drop policy if exists "owner opens files of a viewed chat" on storage.objects;
create policy "owner opens files of a viewed chat" on storage.objects for select to authenticated
  using (bucket_id = 'chat-media' and public.owner_viewing_file(name));

-- The four-tab window is gone, and so is its reader.
drop function if exists public.owner_view_as_read(uuid, text, uuid, bigint, integer);

-- Ask the API to run the check before every request.
do $$ begin
  if exists (select 1 from pg_roles where rolname = 'authenticator') then
    alter role authenticator set pgrst.db_pre_request = 'public.porch_before_request';
    notify pgrst, 'reload config';
    notify pgrst, 'reload schema';
  end if;
end $$;
