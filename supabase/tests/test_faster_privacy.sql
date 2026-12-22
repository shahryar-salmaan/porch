-- 070: the faster policies see exactly what the old per-row checks saw.
begin;
-- some status rows, a friendship, a block, an invisible and a page, so every branch is used
insert into public.presence (user_id, state)
  select id, case when username = 'carol' then 'invisible' else 'online' end from public.profiles
  on conflict (user_id) do update set state = excluded.state;
create temp table people as select u.id as uid, u.email from auth.users u where u.email in ('alice@test', 'bob@test', 'carol@test', 'dave@test');
grant select on people to authenticated;

do $$
declare r record; v_new bigint; v_old bigint; v_msgs_new bigint; v_msgs_old bigint; v_mem_new bigint; v_mem_old bigint;
begin
  for r in select * from people loop
    perform set_config('request.jwt.claim.sub', r.uid::text, true);
    perform set_config('request.jwt.claims', json_build_object('sub', r.uid, 'role', 'authenticated')::text, true);
    set local role authenticated;
    select count(*) into v_new from public.presence;
    select count(*) into v_msgs_new from public.messages;
    select count(*) into v_mem_new from public.chat_members;
    reset role;
    -- the old rules, worked out the old way (as the same person, but without row security)
    select count(*) into v_old from public.presence p
      where public.can_see_status(p.user_id) and (p.state <> 'invisible' or public.owns(p.user_id))
        and not coalesce((select is_page from public.profiles where id = p.user_id), false);
    select count(*) into v_msgs_old from public.messages m
      where public.in_chat(m.chat_id) and (m.expires_at is null or m.expires_at > statement_timestamp());
    select count(*) into v_mem_old from public.chat_members cm where public.in_chat(cm.chat_id);
    if v_new <> v_old then raise exception 'status for %: new % old %', r.email, v_new, v_old; end if;
    if v_msgs_new <> v_msgs_old then raise exception 'messages for %: new % old %', r.email, v_msgs_new, v_msgs_old; end if;
    if v_mem_new <> v_mem_old then raise exception 'members for %: new % old %', r.email, v_mem_new, v_mem_old; end if;
    raise notice '% sees % statuses, % messages, % members', r.email, v_new, v_msgs_new, v_mem_new;
  end loop;
end $$;
select test.ok(true, 'new privacy checks match the old ones for every test person');
rollback;
