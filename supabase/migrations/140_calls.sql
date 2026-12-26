-- 140: Voice calls between two people.
-- The database only knows who calls whom, and when it was answered and ended. The voices never come here: the two
-- phones find each other over the live channel "call:<id>" (only the two can know the id) and talk through Cloudflare.
-- Nothing is recorded. After a call one line stays in the chat ("Voice call · 3:12"), written only by the database.
-- A row in calls is thrown away a day after the call.
-- Safe to run again.
begin;

create table if not exists public.calls (
  id uuid primary key default gen_random_uuid(),
  chat_id uuid not null references public.chats (id) on delete cascade,
  caller uuid not null references public.profiles (id) on delete cascade,
  callee uuid not null references public.profiles (id) on delete cascade,
  state text not null default 'ringing' check (state in ('ringing', 'active', 'ended')),
  result text check (result in ('answered', 'missed', 'cancelled', 'declined', 'busy', 'failed')),
  device text,          -- which of the callee's devices answered, so the others stop ringing
  created_at timestamptz not null default now(),
  answered_at timestamptz,
  ended_at timestamptz,
  check (caller <> callee)
);
create index if not exists calls_caller on public.calls (caller, created_at desc);
create index if not exists calls_callee on public.calls (callee, created_at desc);
create index if not exists calls_open on public.calls (created_at) where state <> 'ended';
alter table public.calls enable row level security;
revoke all on public.calls from public, anon, authenticated;
grant select on public.calls to authenticated;
drop policy if exists "see your calls" on public.calls;
create policy "see your calls" on public.calls for select to authenticated using ((select public.me()) in (caller, callee));

-- "Let people call me", beside the other notification choices.
alter table public.notification_prefs add column if not exists calls boolean not null default true;

-- The line in the chat.
alter table public.messages add column if not exists call jsonb;   -- {"result": "answered", "seconds": 192}
create or replace function public.messages_call_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    if new.call is not null and coalesce(current_setting('porch.call_message', true), '') <> 'on' then raise exception 'not_allowed'; end if;
    return new;
  end if;
  if new.deleted_at is not null then new.call := null;
  else
    new.call := old.call;
    if old.call is not null and new.body is distinct from old.body then raise exception 'not_allowed'; end if;
  end if;
  return new;
end;
$$;
revoke all on function public.messages_call_guard() from public, anon, authenticated;
drop trigger if exists messages_call_guard on public.messages;
create trigger messages_call_guard before insert or update on public.messages for each row execute function public.messages_call_guard();

-- Ends a call and writes its line. Doing it twice changes nothing.
create or replace function porch_private.call_finish(p_call uuid, p_result text)
returns void language plpgsql security definer set search_path = public as $$
declare c public.calls; v_seconds int; v_msg bigint; v_words text;
begin
  select * into c from public.calls where id = p_call for update;
  if c.id is null or c.state = 'ended' then return; end if;
  update public.calls set state = 'ended', ended_at = now(), result = case when c.state = 'active' then 'answered' else p_result end where id = c.id returning * into c;
  v_seconds := case when c.result = 'answered' then greatest(0, extract(epoch from c.ended_at - c.answered_at))::int end;
  -- never tells the caller that they were declined or that the other one was busy: both read "no answer"
  v_words := case c.result when 'answered' then '📞 Voice call · ' || (v_seconds / 60) || ':' || lpad((v_seconds % 60)::text, 2, '0') else '📞 Missed voice call' end;
  if not public.can_send(c.chat_id, c.caller) then return; end if;
  perform set_config('porch.call_message', 'on', true);
  insert into public.messages (chat_id, sender_id, body, client_id, call) values (c.chat_id, c.caller, v_words, c.id,
    jsonb_strip_nulls(jsonb_build_object('result', case when c.result = 'answered' then 'answered' else 'missed' end, 'seconds', v_seconds))) returning id into v_msg;
  perform set_config('porch.call_message', '', true);
  -- a call you took part in, or said no to, is nothing unread
  if c.result in ('answered', 'declined') then
    update public.chat_members m set last_read_id = v_msg where m.chat_id = c.chat_id and m.profile_id = c.callee
       and not exists (select 1 from public.messages x where x.chat_id = c.chat_id and x.id < v_msg and x.id > m.last_read_id and x.sender_id is distinct from c.callee);
  end if;
exception when others then
  -- the call must end even when its line can't be written (a chat with new limits, say)
  perform set_config('porch.call_message', '', true);
  update public.calls set state = 'ended', ended_at = now(), result = case when state = 'active' then 'answered' else p_result end where id = p_call and state <> 'ended';
end;
$$;
revoke all on function porch_private.call_finish(uuid, text) from public, anon, authenticated;

create or replace function public.start_call(p_chat uuid)
returns uuid language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare v_me uuid := public.me(); v_other uuid; v_id uuid; r record;
begin
  if v_me is null or public.is_banned() or public.is_restricted(v_me, 'messages') then raise exception 'not_allowed'; end if;
  perform pg_advisory_xact_lock(hashtextextended('call:' || v_me, 0));   -- one at a time from one person
  select o.profile_id into v_other from public.chats c
    join public.chat_members m on m.chat_id = c.id and m.profile_id = v_me and m.request_state = 'open'
    join public.chat_members o on o.chat_id = c.id and o.profile_id <> v_me and o.request_state = 'open'
    join public.profiles p on p.id = o.profile_id and not p.is_bot
   where c.id = p_chat and c.kind = 'direct';
  if v_other is null or not public.can_send(p_chat, v_me) then raise exception 'call_cant'; end if;
  if exists (select 1 from public.notification_prefs where profile_id = v_other and not calls) then raise exception 'call_off'; end if;
  if (select count(*) from public.calls where caller = v_me and created_at > now() - interval '1 hour') >= 40
     or (select count(*) from public.calls where caller = v_me and callee = v_other and created_at > now() - interval '10 minutes' and result is distinct from 'answered') >= 6 then
    raise exception 'rate_limited' using hint = 'calls';
  end if;
  -- they are calling you at this very moment: take that call instead
  select id into v_id from public.calls where chat_id = p_chat and caller = v_other and callee = v_me and state = 'ringing' and created_at > now() - interval '45 seconds' order by created_at desc limit 1;
  if v_id is not null then return v_id; end if;
  -- calls of yours that never ended (the phone switched off)
  for r in select id from public.calls where caller = v_me and state <> 'ended' loop perform porch_private.call_finish(r.id, 'cancelled'); end loop;
  insert into public.calls (chat_id, caller, callee) values (p_chat, v_me, v_other) returning id into v_id;
  return v_id;
end;
$$;

-- True for the first device that answers; the others stop ringing.
create or replace function public.answer_call(p_call uuid, p_device text)
returns boolean language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() or coalesce(p_device, '') = '' or length(p_device) > 64 then return false; end if;
  update public.calls set state = 'active', answered_at = now(), device = p_device
   where id = p_call and callee = v_me and state = 'ringing' and created_at > now() - interval '60 seconds';
  if found then return true; end if;
  return exists (select 1 from public.calls where id = p_call and callee = v_me and state = 'active' and device = p_device);   -- asked twice
end;
$$;

create or replace function public.end_call(p_call uuid, p_why text default 'cancelled')
returns void language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare v_me uuid := public.me(); c public.calls;
begin
  select * into c from public.calls where id = p_call and v_me in (caller, callee);
  if c.id is null or c.state = 'ended' then return; end if;
  perform porch_private.call_finish(c.id, case
    when v_me = c.callee and p_why in ('declined', 'busy') then p_why
    when p_why = 'failed' then 'failed'
    when c.created_at < now() - interval '30 seconds' then 'missed'
    when v_me = c.caller then 'cancelled'
    else 'missed' end);
end;
$$;

-- The file helper asks this before it gives a way through Cloudflare: am I one of the two, and is the call going on?
create or replace function public.call_open(p_call uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (select 1 from public.calls where id = p_call and public.me() in (caller, callee) and state <> 'ended' and created_at > now() - interval '6 hours') and not public.is_banned();
$$;

-- Muted and ignored chats don't ring, as their messages don't.
create or replace function public.call_rings(p_chat uuid, p_who uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (select 1 from public.chat_members where chat_id = p_chat and profile_id = p_who and request_state = 'open' and (muted_until is null or muted_until <= now()))
     and not exists (select 1 from public.ignored_chats where chat_id = p_chat and profile_id = p_who);
$$;

-- An incoming call for a device that was just woken up: who it is. Null when it is over already.
create or replace function public.my_ringing_call()
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object('id', c.id, 'chat_id', c.chat_id, 'ago', extract(epoch from now() - c.created_at)::int, 'person', public.push_actor(c.caller))
    from public.calls c
   where c.callee = public.me() and c.state = 'ringing' and c.created_at > now() - interval '45 seconds' and public.call_rings(c.chat_id, c.callee)
   order by c.created_at desc limit 1;
$$;

-- What the notification sender needs (server only: it returns phone addresses).
create or replace function public.push_call_facts(p_call uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select public.push_phones(c.callee) || jsonb_build_object('caller', public.push_actor(c.caller))
    from public.calls c where c.id = p_call and public.call_rings(c.chat_id, c.callee);
$$;

-- Every minute would be waste: once an hour, calls nobody ended, and old rows.
create or replace function public.tidy_calls()
returns void language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare r record;
begin
  for r in select id from public.calls where (state = 'ringing' and created_at < now() - interval '3 minutes') or (state = 'active' and created_at < now() - interval '6 hours') limit 500 loop
    perform porch_private.call_finish(r.id, 'missed');
  end loop;
  delete from public.calls where state = 'ended' and created_at < now() - interval '1 day';
end;
$$;

revoke all on function public.start_call(uuid), public.answer_call(uuid, text), public.end_call(uuid, text), public.call_open(uuid), public.my_ringing_call(),
  public.call_rings(uuid, uuid), public.push_call_facts(uuid), public.tidy_calls() from public, anon, authenticated;
grant execute on function public.start_call(uuid), public.answer_call(uuid, text), public.end_call(uuid, text), public.call_open(uuid), public.my_ringing_call() to authenticated;
grant execute on function public.push_call_facts(uuid) to service_role;

do $$ begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-old-calls', '41 * * * *', 'select public.tidy_calls()');
  end if;
end $$;

-- Live: each person hears only of calls to or from themselves (the apps filter on caller and callee).
do $$ begin
  if exists (select from pg_publication where pubname = 'supabase_realtime')
     and not exists (select from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'calls') then
    alter publication supabase_realtime add table public.calls;
  end if;
end $$;

-- The phone rings through the same webhook as messages: its address and secret are copied from there, never shown.
do $$ declare d text;
begin
  select pg_get_triggerdef(t.oid) into d from pg_trigger t join pg_proc p on p.oid = t.tgfoid join pg_namespace n on n.oid = p.pronamespace
   where t.tgrelid = 'public.messages'::regclass and not t.tgisinternal and n.nspname = 'supabase_functions' and p.proname = 'http_request' limit 1;
  if d is null then raise notice 'no push webhook here: calls ring only while Porch is open'; return; end if;
  drop trigger if exists calls_push on public.calls;
  execute 'create trigger calls_push after insert or update on public.calls ' || substring(d from position('FOR EACH ROW' in d));
end $$;

notify pgrst, 'reload schema';
commit;
