-- 161: a reaction on a story is told as a notification, once per person and story.
begin;
insert into auth.users (email, raw_user_meta_data) values
 ('st_a@test', '{"username":"storya","display_name":"A"}'), ('st_b@test', '{"username":"storyb","display_name":"B"}');
select id as ua from auth.users where email='st_a@test' \gset
select id as ub from auth.users where email='st_b@test' \gset
select id as pa from public.profiles where username='storya' \gset
select id as pb from public.profiles where username='storyb' \gset
insert into public.stories (profile_id, text_body, audience) values (:'pa', 'hi', 'everyone') returning id as story \gset
create function pg_temp.told() returns text language sql security definer as $$
  select coalesce(string_agg(reaction, ',' order by id), '') from public.notifications where kind = 'story_reaction' and user_id = (select id from public.profiles where username = 'storya') $$;
set local role authenticated;
set local request.jwt.claim.sub = :'ub';
insert into public.story_reactions (story_id, profile_id, emoji) values (:story, :'pb', '❤️');
select test.ok(pg_temp.told() = '❤️', 'a heart is told');
update public.story_reactions set emoji = '😂' where story_id = :story and profile_id = :'pb';
select test.ok(pg_temp.told() = '😂', 'changing it changes the line');
reset role;
select max(id) as before from public.notifications where kind = 'story_reaction' \gset
set local role authenticated;
update public.story_reactions set emoji = '💖' where story_id = :story and profile_id = :'pb';
select test.ok(pg_temp.told() = '💖', 'a super heart is one line too');
reset role;
select test.ok((select max(id) from public.notifications where kind = 'story_reaction') > :before, 'and it is told anew');
set local role authenticated;
delete from public.story_reactions where story_id = :story and profile_id = :'pb';
select test.ok(pg_temp.told() = '', 'taking it back takes the line away');
insert into public.story_reactions (story_id, profile_id, emoji) values (:story, :'pb', '❤️');
reset role;
delete from public.stories where id = :story;
select test.ok(pg_temp.told() = '❤️', 'it stays when the story ends');
insert into public.stories (profile_id, text_body, audience) values (:'pa', 'two', 'everyone') returning id as story2 \gset
insert into public.notification_prefs (profile_id, reactions) values (:'pa', false) on conflict (profile_id) do update set reactions = false;
insert into public.story_reactions (story_id, profile_id, emoji) values (:story2, :'pb', '❤️');
select test.ok(not exists (select 1 from public.notifications where kind = 'story_reaction' and story_id = :story2), 'not when they turned reactions off');
rollback;
