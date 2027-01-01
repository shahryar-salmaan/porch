begin;
-- 197: A chat with yourself, for your own notes, links and photos (the owner's wish, 2 Jan 2027). It is an ordinary one-to-one chat
-- with only you in it (direct_key "you:you"), so everything else works as it does: search, pins, photos, disappearing messages.
-- Nobody is told, nobody else can open it, and it goes with the profile. Safe to run again.
do $$
declare d text; n text;
begin
  d := replace(pg_get_functiondef('public.start_direct_chat(uuid)'::regprocedure), chr(13), '');
  if d not like '%with yourself%' then
    n := replace(d, '  if not public.can_reach(v_me, p_other) then', '  if p_other = v_me then   -- a chat with yourself
    insert into public.chats (kind, direct_key, created_by) values (''direct'', v_key, v_me) on conflict (direct_key) do nothing returning id into v_id;
    if v_id is null then select id into v_id from public.chats where direct_key = v_key; end if;
    insert into public.chat_members (chat_id, profile_id) values (v_id, v_me) on conflict do nothing;
    return v_id;
  end if;
  if not public.can_reach(v_me, p_other) then');
    if n = d then raise exception 'migration 197: start_direct_chat looks different'; end if;
    execute n;
  end if;
  d := replace(pg_get_functiondef('public.chat_inbox(boolean)'::regprocedure), chr(13), '');
  if d not like '%you:you%' then
    n := replace(d, 'and o.profile_id <> mine.profile_id limit 1', 'and (o.profile_id <> mine.profile_id or ch.direct_key = mine.profile_id || '':'' || mine.profile_id) limit 1   -- you:you is you');
    n := replace(n, 'coalesce(lm.sender_id=mine.profile_id and op.last_read_id>=lm.id', 'coalesce(lm.sender_id=mine.profile_id and op.id<>mine.profile_id and op.last_read_id>=lm.id');
    if n = d or n not like '%op.id<>mine%' then raise exception 'migration 197: chat_inbox looks different'; end if;
    execute n;
  end if;
  -- the profile goes: its chat with itself goes with it, and the files in it
  d := replace(pg_get_functiondef('porch_private.photos_go(uuid)'::regprocedure), chr(13), '');
  if d not like '%v_self%' then
    n := replace(d, 'declare v_names text[];
begin', 'declare v_names text[]; v_self uuid;
begin
  select id into v_self from public.chats where direct_key = p_profile || '':'' || p_profile;
  if v_self is not null then
    insert into public.files_to_delete (names)
    select array_agg(''chat-media/'' || n) from (
      select n, row_number() over () i from (
        select f.name n from public.stored_files f where f.bucket = ''chat-media'' and f.name like p_profile || ''/'' || v_self || ''/%''
        union select o.name from storage.objects o where o.bucket_id = ''chat-media'' and o.name like p_profile || ''/'' || v_self || ''/%'') f) g
     group by (i - 1) / 100;
    delete from public.stored_files where bucket = ''chat-media'' and name like p_profile || ''/'' || v_self || ''/%'';
    delete from public.chats where id = v_self;
  end if;');
    if n = d then raise exception 'migration 197: photos_go looks different'; end if;
    execute n;
  end if;
end $$;
revoke all on function porch_private.photos_go(uuid) from public, anon, authenticated;
commit;
