\set ON_ERROR_STOP 1
begin;
select id as alice from auth.users where email = 'alice@test' \gset
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice_profile from public.profiles where username = 'alice' \gset
select id as bob_profile from public.profiles where username = 'bob' \gset

update public.profiles set is_private = false, public_preview_enabled = false where id in (:'alice_profile', :'bob_profile');
update public.account_settings set active_profile = :'alice_profile' where owner_id = :'alice';
update public.account_settings set active_profile = :'bob_profile' where owner_id = :'bob';
delete from public.banned_accounts where owner_id in (:'alice', :'bob');

select test.ok(not has_function_privilege('anon', 'public.get_public_profile_preview(text)', 'EXECUTE')
  and not has_function_privilege('authenticated', 'public.get_public_profile_preview(text)', 'EXECUTE')
  and has_function_privilege('service_role', 'public.get_public_profile_preview(text)', 'EXECUTE'), 'only server can look up a preview');
select test.ok(not has_function_privilege('anon', 'public.set_public_profile_preview(uuid, boolean)', 'EXECUTE'), 'guests cannot opt a profile in');
select test.ok(not exists (select from public.get_public_profile_preview('alice')), 'opt-in is off by default');
select test.ok((select column_default from information_schema.columns where table_schema = 'public'
  and table_name = 'profiles' and column_name = 'public_preview_enabled') = 'false', 'new profiles default off');

select set_config('request.jwt.claim.sub', :'alice', true);
set local role authenticated;
select test.expect_error(format('select public.set_public_profile_preview(%L, true)', :'bob_profile'), 'public_preview_unavailable');
select test.ok(public.set_public_profile_preview(:'alice_profile', true), 'active owner can opt in');
select test.expect_error($$update public.profiles set public_preview_enabled = true where username = 'bob'$$, 'permission denied');
reset role;
select test.ok((select array_agg(key order by key) from public.get_public_profile_preview('alice') p
  cross join lateral jsonb_object_keys(to_jsonb(p)) as x(key))
  = array['avatar_url','bio','display_name','username'], 'exactly four public fields');
select test.ok(not exists (select from public.get_public_profile_preview('bob')), 'other profiles stay hidden');
select test.ok(not exists (select from public.get_public_profile_preview('ali%')), 'guest lookup is an exact handle');

insert into public.banned_accounts(owner_id, reason) values (:'alice', 'test');
select test.ok(not exists (select from public.get_public_profile_preview('alice')), 'suspended owner preview hidden');
delete from public.banned_accounts where owner_id = :'alice';

set local role service_role;
do $$ begin
  if not exists (select from public.get_public_profile_preview('alice')) then
    raise exception 'server role could not resolve opted-in profile';
  end if;
end $$;
reset role;

set local role authenticated;
select test.ok(not public.set_public_profile_preview(:'alice_profile', false), 'owner can opt out');
reset role;
select test.ok(not exists (select from public.get_public_profile_preview('alice')), 'opt-out immediately hides preview');
set local role authenticated;
select test.ok(public.set_public_profile_preview(:'alice_profile', true), 'owner can explicitly opt back in');
update public.profiles set is_private = true where username = 'alice';
select test.expect_error(format('select public.set_public_profile_preview(%L, true)', :'alice_profile'), 'public_preview_unavailable');
reset role;
select test.ok(not exists (select from public.get_public_profile_preview('alice')), 'private profiles never returned');
update public.profiles set is_private = false where username = 'alice';
select test.ok(not exists (select from public.get_public_profile_preview('alice')), 'going public again does not restore consent');
rollback;
