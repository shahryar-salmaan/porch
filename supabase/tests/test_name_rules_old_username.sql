-- 159: an old username still leads to the person, until somebody else takes it.
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('ou_a@test', '{"username":"oldie","display_name":"A"}'), ('ou_b@test', '{"username":"ouberta","display_name":"B"}');
select id as ua from auth.users where email='ou_a@test' \gset
select id as ub from auth.users where email='ou_b@test' \gset
select id as pa from public.profiles where username='oldie' \gset
select id as pb from public.profiles where username='ouberta' \gset
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
update public.profiles set username = 'newbie' where id = :'pa';
set local request.jwt.claim.sub = :'ub';
select test.ok((select username = 'newbie' and display_name = 'A' from public.people_by_username(array['Oldie'])), 'the old one leads to them');
select test.ok((select count(*) from public.people_by_username(array['newbie', 'nobody.here', 'ouberta'])) = 2, 'and the usual ones as before');
select test.expect_error($$select * from porch_private.old_usernames$$, 'permission denied');
reset role;
insert into porch_private.reserved_words (word, anywhere) values ('oldie', false);
set local role authenticated;
select test.ok(not exists (select 1 from public.people_by_username(array['oldie'])), 'a word nobody can take leads to nobody');
select test.ok((select count(*) from public.people_by_username(array['newbie'])) = 1, 'the name they have now still does');
reset role;
delete from porch_private.reserved_words where word = 'oldie';
set local role authenticated;
set local request.jwt.claim.sub = :'ua';
insert into public.blocks (blocker, blocked) values (:'pa', :'pb');
set local request.jwt.claim.sub = :'ub';
select test.ok(not exists (select 1 from public.people_by_username(array['oldie', 'newbie'])), 'not for someone they blocked');
reset role;
set local request.jwt.claim.sub = '';
update public.profiles set username = 'oldie' where id = :'pb';
set local role authenticated;
set local request.jwt.claim.sub = :'ub';
select test.ok((select username = 'oldie' and display_name = 'B' from public.people_by_username(array['oldie'])), 'somebody else has it now');
reset role;
select test.ok(not exists (select 1 from porch_private.old_usernames where username = 'oldie'), 'and it no longer leads to the first one');
rollback;
