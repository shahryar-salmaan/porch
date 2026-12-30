\set ON_ERROR_STOP on
begin;
insert into auth.users(email,raw_user_meta_data) values
 ('bundle170a@test','{"username":"bundle170a","display_name":"First"}'),
 ('bundle170b@test','{"username":"bundle170b","display_name":"Second"}');
select id as uid from auth.users where email='bundle170a@test' \gset
select id as other from auth.users where email='bundle170b@test' \gset
select id as pid from public.profiles where username='bundle170a' \gset
set local role authenticated;
set local request.jwt.claim.sub = :'uid';
select test.ok(public.my_profile_bundle(:'uid') = jsonb_build_object(
  'owned', (select jsonb_agg(jsonb_build_object('is_main',o.is_main,'profile',to_jsonb(p)))
    from public.profile_owners o left join public.profiles p on p.id=o.profile_id where o.owner_id=:'uid'),
  'active', (select active_profile from public.account_settings where owner_id=:'uid'),
  'pages','[]'::jsonb), 'combined profile equals the individual reads');
select test.ok(public.my_profile_bundle(:'uid') #>> '{owned,0,profile,id}' = :'pid','only the signed-in profile');
select test.ok(public.my_profile_bundle(:'other') is null,'cannot request another account');
select test.ok(not has_function_privilege('anon','public.my_profile_bundle(uuid)','execute'),'no anonymous profile bundles');
set local porch.view_as = 'test';
select test.ok(public.my_profile_bundle(:'uid') is null,'audited views never use the bundle');
rollback;
