-- 107: polls in group chats. Safe to re-run.
-- A poll is a message: its words are the question, and messages.poll holds the choices and the votes, so it is
-- seen, sent live, deleted and expired exactly like any other message in that chat (same rules, no new table to watch).
-- Votes in a chat are NOT secret: everyone in the group sees who picked what (the app and the privacy page say so).
-- Shape: {"options": ["Pizza", "Biryani"], "multi": false, "ended": false, "votes": {"<profile id>": [0]}}

alter table public.messages add column if not exists poll jsonb;
create index if not exists messages_with_poll_idx on public.messages (id) where poll is not null;

create or replace function public.messages_poll_guard()
returns trigger language plpgsql security definer set search_path = public as $$
declare v_options text[];
begin
  if tg_op = 'UPDATE' then
    if new.deleted_at is not null then new.poll := null;   -- a deleted poll takes its votes with it
    elsif old.poll is not null and new.body is distinct from old.body then raise exception 'poll_no_edit'; end if;
    return new;
  end if;
  if new.poll is null then return new; end if;
  if new.kind <> 'text' or new.image_url is not null or new.audio_url is not null
     or not exists (select 1 from public.chats where id = new.chat_id and kind = 'group') then raise exception 'poll_groups_only'; end if;
  if jsonb_typeof(new.poll) <> 'object' or jsonb_typeof(new.poll->'options') is distinct from 'array'
     or jsonb_array_length(new.poll->'options') > 10 or char_length(new.body) > 310 then raise exception 'poll_bad'; end if;
  select array_agg(trim(x) order by n) into v_options
    from jsonb_array_elements_text(new.poll->'options') with ordinality o(x, n) where trim(coalesce(x, '')) <> '';
  if coalesce(cardinality(v_options), 0) < 2 or exists (select 1 from unnest(v_options) x where char_length(x) > 80)
     or (select count(distinct lower(x)) from unnest(v_options) x) < cardinality(v_options) then raise exception 'poll_bad'; end if;
  -- only the choices are the sender's: a new poll never comes with votes in it
  new.poll := jsonb_build_object('options', to_jsonb(v_options), 'multi', coalesce(new.poll->'multi' = 'true'::jsonb, false), 'ended', false, 'votes', '{}'::jsonb);
  return new;
end;
$$;
revoke all on function public.messages_poll_guard() from public, anon, authenticated;
drop trigger if exists messages_poll_guard on public.messages;
create trigger messages_poll_guard before insert or update on public.messages
  for each row execute function public.messages_poll_guard();

-- Your choices in a poll, all of them at once (so asking twice changes nothing). Empty: takes your vote back.
create or replace function public.vote_chat_poll(p_message bigint, p_choices int[])
returns jsonb language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); m public.messages; v_mine int[];
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select * into m from public.messages where id = p_message for update;   -- one vote at a time, so none is lost
  if m.id is null or m.poll is null or m.deleted_at is not null or (m.expires_at is not null and m.expires_at <= now())
     or not exists (select 1 from public.chat_members where chat_id = m.chat_id and profile_id = v_me and request_state = 'open') then raise exception 'poll_gone'; end if;
  if (m.poll->>'ended')::boolean then raise exception 'poll_ended'; end if;
  select coalesce(array_agg(distinct c order by c), '{}') into v_mine from unnest(p_choices) c where c is not null;
  if exists (select 1 from unnest(v_mine) c where c < 0 or c >= jsonb_array_length(m.poll->'options'))
     or (cardinality(v_mine) > 1 and not (m.poll->>'multi')::boolean) then raise exception 'poll_bad'; end if;
  if cardinality(v_mine) = 0 then m.poll := m.poll #- array['votes', v_me::text];
  else m.poll := jsonb_set(m.poll, array['votes', v_me::text], to_jsonb(v_mine)); end if;
  update public.messages set poll = m.poll where id = p_message and poll is distinct from m.poll;
  return m.poll;
end;
$$;

-- Whoever made the poll, or an admin of the group, closes it. The results stay.
create or replace function public.end_chat_poll(p_message bigint)
returns jsonb language plpgsql security definer set search_path = public as $$
declare v_me uuid := public.me(); m public.messages;
begin
  if v_me is null or public.is_banned() then raise exception 'not_allowed'; end if;
  select * into m from public.messages where id = p_message for update;
  if m.id is null or m.poll is null or m.deleted_at is not null
     or not exists (select 1 from public.chat_members where chat_id = m.chat_id and profile_id = v_me and (role = 'admin' or m.sender_id = v_me)) then
    raise exception 'not_allowed'; end if;
  m.poll := jsonb_set(m.poll, '{ended}', 'true');
  update public.messages set poll = m.poll where id = p_message and poll is distinct from m.poll;
  return m.poll;
end;
$$;

-- A deleted profile's votes go with it.
create or replace function public.profile_poll_votes_gone()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  update public.messages set poll = poll #- array['votes', old.id::text] where poll is not null and poll->'votes' ? old.id::text;
  return old;
end;
$$;
revoke all on function public.profile_poll_votes_gone() from public, anon, authenticated;
drop trigger if exists profile_poll_votes_gone on public.profiles;
create trigger profile_poll_votes_gone before delete on public.profiles
  for each row execute function public.profile_poll_votes_gone();

revoke all on function public.vote_chat_poll(bigint, int[]), public.end_chat_poll(bigint) from public, anon;
grant execute on function public.vote_chat_poll(bigint, int[]), public.end_chat_poll(bigint) to authenticated;
notify pgrst, 'reload schema';
