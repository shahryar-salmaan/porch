-- 088: group rules and the joining question.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('gr_a@test', '{"username":"gra","display_name":"A"}'),
 ('gr_b@test', '{"username":"grb","display_name":"B"}'),
 ('gr_c@test', '{"username":"grc","display_name":"C"}');
select id as ua from auth.users where email='gr_a@test' \gset
select id as ub from auth.users where email='gr_b@test' \gset
select id as uc from auth.users where email='gr_c@test' \gset
select id as pb from public.profiles where username='grb' \gset
set local role authenticated;

set local request.jwt.claim.sub = :'ua';
select public.create_community('gr-club', 'Club', '', 'private') as gid \gset
select id as gid from public.communities where slug = 'gr-club' \gset
select public.set_group_rules(:'gid', '  Be kind.  ', 'Why do you want to join?');
select test.ok((select rules from public.communities where id = :'gid') = 'Be kind.', 'rules saved and trimmed');

set local request.jwt.claim.sub = :'ub';
select test.expect_error(format('select public.set_group_rules(%L, ''x'', ''y'')', :'gid'), 'group admins only');
select test.ok(public.join_community_with_answer(:'gid', 'I love clubs') = 'requested', 'B asks to join');
select test.ok((select count(*) from public.community_join_answers) = 1, 'B sees their own answer');
select test.expect_error(format('insert into public.community_join_answers values (%L, %L, ''x'')', :'gid', :'pb'), 'permission denied');

set local request.jwt.claim.sub = :'uc';
select test.ok((select count(*) from public.community_join_answers) = 0, 'C cannot read the answer');

set local request.jwt.claim.sub = :'ua';
select test.ok((select answer from public.community_join_answers where profile_id = :'pb') = 'I love clubs', 'the admin reads the answer');
select public.approve_member(:'gid', :'pb', true);
select test.ok((select count(*) from public.community_join_answers) = 0, 'answer dropped once approved');

rollback;
