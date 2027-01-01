-- 186: a group chat has a creator nobody else can remove, and an admin can stop being one.
begin;
select id as u_alice from auth.users where email = 'alice@test' \gset
select id as u_bob from auth.users where email = 'bob@test' \gset
select id as u_carol from auth.users where email = 'carol@test' \gset
select id as alice from public.profiles where username = 'alice' \gset
select id as bob from public.profiles where username = 'bob' \gset
select id as carol from public.profiles where username = 'carol' \gset
-- made here by hand: who may be added to a group is tested elsewhere
insert into public.chats (id, kind, name, created_by) values ('18600000-0000-0000-0000-000000000001', 'group', 'Roof', :'alice');
\set g '18600000-0000-0000-0000-000000000001'
insert into public.chat_members (chat_id, profile_id, role, creator, joined_at) values (:'g', :'alice', 'admin', true, now() - interval '3 days'),
  (:'g', :'bob', 'member', false, now() - interval '2 days'), (:'g', :'carol', 'member', false, now() - interval '1 day');
create function pg_temp.who(p uuid) returns text language sql security definer as $$
  select role || case when creator then '+' else '' end from public.chat_members where chat_id = '18600000-0000-0000-0000-000000000001' and profile_id = p $$;
create function pg_temp.said() returns text language sql security definer as $$
  select body from public.messages where chat_id = '18600000-0000-0000-0000-000000000001' order by id desc limit 1 $$;
set role authenticated;

select set_config('request.jwt.claim.sub', :'u_bob', false);
select test.expect_error(format($$select public.remove_group_member(%L, %L)$$, :'g', :'carol'), 'not_group_admin');
select test.expect_error(format($$select public.make_group_creator(%L, %L)$$, :'g', :'bob'), 'not_group_admin');
select test.expect_error($$update public.chat_members set creator = true$$, 'permission denied');

select set_config('request.jwt.claim.sub', :'u_alice', false);
select test.ok((select creator from public.chat_members where chat_id = :'g' and profile_id = :'alice'), 'everyone in the group sees who the creator is');
select test.expect_error(format($$select public.set_group_admin(%L, %L, false)$$, :'g', :'alice'), 'hand_over_first');
select public.set_group_admin(:'g', :'bob', true);
select public.set_group_admin(:'g', :'carol', true);

-- an admin against the creator, and against another admin
select set_config('request.jwt.claim.sub', :'u_bob', false);
select test.expect_error(format($$select public.remove_group_member(%L, %L)$$, :'g', :'alice'), 'protected_creator');
select test.expect_error(format($$select public.set_group_admin(%L, %L, false)$$, :'g', :'alice'), 'protected_creator');
select test.expect_error(format($$select public.remove_group_member(%L, %L)$$, :'g', :'carol'), 'needs_creator');
select test.expect_error(format($$select public.set_group_admin(%L, %L, false)$$, :'g', :'carol'), 'needs_creator');
select test.expect_error(format($$select public.make_group_creator(%L, %L)$$, :'g', :'bob'), 'needs_creator');
-- stepping down
select public.set_group_admin(:'g', :'bob', false);
select test.ok(pg_temp.who(:'bob') = 'member' and pg_temp.said() like '% is no longer an admin', 'an admin can stop being one');
select test.expect_error(format($$select public.set_group_admin(%L, %L, true)$$, :'g', :'bob'), 'not_group_admin');

-- handing over: the old creator stays an admin, and is then one like the others
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.set_group_admin(:'g', :'carol', false);
select public.make_group_creator(:'g', :'bob');
select test.ok(pg_temp.who(:'bob') = 'admin+' and pg_temp.who(:'alice') = 'admin' and pg_temp.said() like '% made % the group creator', 'handed over');
select test.expect_error(format($$select public.remove_group_member(%L, %L)$$, :'g', :'bob'), 'protected_creator');
select public.set_group_admin(:'g', :'alice', false);
select test.ok(pg_temp.who(:'alice') = 'member', 'and can step down now');

-- leaving: an admin is next, before a member who has been there longer
select set_config('request.jwt.claim.sub', :'u_bob', false);
select public.set_group_admin(:'g', :'carol', true);
select public.leave_chat(:'g');
select test.ok(pg_temp.who(:'carol') = 'admin+' and pg_temp.who(:'alice') = 'member' and pg_temp.said() like '% is the group creator now', 'the admin is next');
-- no admin left: the one who has been there the longest
select set_config('request.jwt.claim.sub', :'u_carol', false);
select public.leave_chat(:'g');
select test.ok(pg_temp.who(:'alice') = 'admin+', 'a group is never without a creator');
select set_config('request.jwt.claim.sub', :'u_alice', false);
select public.leave_chat(:'g');
reset role;
select test.ok(not exists (select 1 from public.chats where id = :'g'), 'an empty group goes');
select test.ok(not exists (select 1 from public.chats c where c.kind = 'group' and (select count(*) from public.chat_members m where m.chat_id = c.id and m.creator and m.role = 'admin') <> 1
  and exists (select 1 from public.chat_members m where m.chat_id = c.id and not exists (select 1 from public.bots b where b.profile_id = m.profile_id))), 'every group has one creator');
rollback;
