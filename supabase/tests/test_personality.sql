-- 177: the personality test's result: its own audience, only through save_personality.
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('pe_a@test', '{"username":"pea","display_name":"A"}'), ('pe_b@test', '{"username":"peb","display_name":"B"}');
select id as a from auth.users where email = 'pe_a@test' \gset
select id as b from auth.users where email = 'pe_b@test' \gset
select id as pa from public.profiles where username = 'pea' \gset
select test.ok(not has_function_privilege('anon', 'public.save_personality(text,text,boolean)', 'execute'), 'not without an account');
set role authenticated;
select set_config('request.jwt.claim.sub', :'a', false);
select public.save_personality('INFP-62-75-81-56', 'friends');
select test.ok((select personality = 'INFP-62-75-81-56' and personality_for = 'friends' from public.profile_about(:'pa')), 'A has it');
select test.ok(public.profile_preview('friend')->'about'->>'personality' <> '' and public.profile_preview('public')->'about'->>'personality' = '', 'View as says the same');
select test.expect_error($$select public.save_personality('XXXX-62-75-81-56')$$, 'personality_check');
select test.expect_error($$select public.save_personality('INFP-62-75-81-400')$$, 'personality_check');
select test.expect_error($$select public.save_personality('INFP-62-75-81-56', 'staff')$$, 'personality_for_check');
select set_config('request.jwt.claim.sub', :'b', false);
select test.ok(coalesce((select personality from public.profile_about(:'pa')), '') = '', 'a stranger does not see it');
select set_config('request.jwt.claim.sub', :'a', false);
select public.save_personality('INFP-62-75-81-56', 'everyone');
select set_config('request.jwt.claim.sub', :'b', false);
select test.ok((select personality like 'INFP%' and personality_for is null from public.profile_about(:'pa')), 'everyone sees it, not who it is for');
select set_config('request.jwt.claim.sub', :'a', false);
select public.save_personality('');
select test.ok((select personality = '' from public.profile_about(:'pa')), 'taken away again');
reset role;
select test.ok(position('personality' in coalesce(public.public_page('pea')::text, '')) = 0, 'never on the public page');
rollback;
