-- 058: faster @mention suggestions keep the same rules.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') and blocked in (:'p_bob', :'p_alice', :'p_carol');

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(exists (select 1 from public.mention_suggestions('ali') where username = 'alice'), 'finds people by the start of their username');
select test.ok(not exists (select 1 from public.mention_suggestions('bo') where username = 'bob'), 'never suggests yourself');
select public.start_direct_chat(:'p_alice') as chat \gset
select test.ok((select array_agg(username) from public.mention_suggestions('', :'chat')) = array['alice'], 'in a chat: only its members');
reset role;
insert into public.blocks (blocker, blocked) values (:'p_alice', :'p_bob');
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok(not exists (select 1 from public.mention_suggestions('ali') where username = 'alice'), 'not someone who blocked you');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists (select 1 from public.mention_suggestions('bo') where username = 'bob'), 'not someone you blocked');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists (select 1 from public.mention_suggestions('', :'chat')), 'nothing from a chat you are not in');
reset role;
rollback;
