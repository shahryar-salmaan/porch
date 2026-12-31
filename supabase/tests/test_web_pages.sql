-- 173: a public page shows only what is for everyone, and nothing when it shouldn't exist.
\set ON_ERROR_STOP on
begin;
insert into auth.users(email,raw_user_meta_data) values
 ('page173@test','{"username":"page173","display_name":"Page Person"}'), ('other173@test','{"username":"other173","display_name":"Other"}');
select id as uid from auth.users where email='page173@test' \gset
select id as pid from public.profiles where username='page173' \gset
insert into public.profile_details (profile_id, visibility, work, education, current_city, gender, birthday, website, field_visibility)
 values (:'pid', 'friends', 'Secret job', '', 'Sylhet', 'female', '2000-02-03', 'https://example.com', '{"website":"everyone"}')
 on conflict (profile_id) do update set visibility=excluded.visibility, work=excluded.work, current_city=excluded.current_city,
   gender=excluded.gender, birthday=excluded.birthday, website=excluded.website, field_visibility=excluded.field_visibility;
insert into public.posts (author_id, body, audience) values (:'pid','for everyone','public'), (:'pid','for friends','friends'), (:'pid','just me','only_me');
insert into public.posts (author_id, body, audience, hidden_from_profile) values (:'pid','hidden one','public',true);
insert into public.posts (author_id, body, audience, quote_of) select :'pid','a quote','public', id from public.posts where author_id=:'pid' and body='for friends';

insert into porch_private.rules(key,value) values ('web.pages',0) on conflict (key) do update set value=0;
select test.ok(public.public_page('page173') is null, 'the owner can close all pages at once');
delete from porch_private.rules where key='web.pages';
set local role anon;
select test.ok(public.public_page(' Page173 ') #>> '{profile,display_name}' = 'Page Person', 'opens without an account');
select test.ok((select jsonb_agg(x->>'body') from jsonb_array_elements(public.public_page('page173')->'posts') x) = '["for everyone"]', 'only their posts for everyone');
select test.ok(public.public_page('page173')->'about' = '{"website":"https://example.com"}', 'About: only what is set to Everyone');
select test.ok(public.public_page('page173')::text !~* 'secret job|sylhet|2000|female|gender|birthday|friends|owner', 'nothing private slips out');
select test.ok(public.public_page('nobody173') is null, 'a name nobody has');
reset role;
update public.profiles set is_private = true where id = :'pid';
select test.ok(public.public_page('page173') is null, 'nothing of a private profile');
update public.profiles set is_private = false where id = :'pid';
set local role authenticated; set local request.jwt.claim.sub = :'uid';
update public.profiles set web_page = false where id = :'pid';
update public.profiles set web_page = false where username = 'other173';
reset role;
select test.ok(public.public_page('page173') is null, 'turned off by the person');
select test.ok((select web_page from public.profiles where username='other173'), 'nobody can change somebody else''s');
update public.profiles set web_page = true where id = :'pid';
insert into public.banned_accounts(owner_id, reason) values (:'uid','x');
select test.ok(public.public_page('page173') is null, 'nothing of a suspended account');
rollback;
