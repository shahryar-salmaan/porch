-- 144: stories end after 24 hours, with their video and picture; highlights stay; videos in stories.
\set ON_ERROR_STOP on
begin;
reset role;
insert into auth.users (id, email, raw_user_meta_data) values
 ('f1440000-0000-0000-0000-000000000001', 's1@example.com', '{"username":"end_ann","display_name":"Ann","birth_date":"1999-01-01"}'),
 ('f1440000-0000-0000-0000-000000000002', 's2@example.com', '{"username":"end_ben","display_name":"Ben","birth_date":"1999-01-01"}');
select id as ann from public.profiles where username = 'end_ann' \gset
select id as ben from public.profiles where username = 'end_ben' \gset
insert into public.chats (id, kind) values ('f1440000-0000-4000-8000-0000000000aa', 'group');
insert into public.chat_members (chat_id, profile_id) values ('f1440000-0000-4000-8000-0000000000aa', :'ann'), ('f1440000-0000-4000-8000-0000000000aa', :'ben') on conflict do nothing;
select 'https://x.supabase.co/storage/v1/object/public/photos/' || :'ann' || '/' as base, :'ann' || '/story-1.mp4' as v \gset

select set_config('request.jwt.claim.sub', 'f1440000-0000-0000-0000-000000000001', true);
set local role authenticated;
select test.ok((public.my_video_room()->>'stories_left')::int = 5, 'five a day');
select test.ok(public.file_add('videos', :'v', 5000000, 'video/mp4') = 'ok', 'a story''s video');
select test.ok((public.my_video_room()->>'posts_left')::int = 3 and (public.my_video_room()->>'stories_left')::int = 4, 'counted with stories, not posts');
select jsonb_build_object('name', :'v', 'seconds', 5, 'w', 720, 'h', 1280) as j \gset
select test.expect_error(format('insert into public.posts (author_id, body, audience, image_url, video) values (%L, %L, %L, %L, %L)', :'ann', 'x', 'public', :'base' || 'p.jpg', :'j'), 'video_bad');
insert into public.stories (profile_id, image_url, audience, video) values (:'ann', :'base' || 'film.jpg', 'everyone', :'j') returning id as film, video as saved \gset
select test.ok((:'saved'::jsonb->>'until')::timestamptz between now() + interval '23 hours' and now() + interval '25 hours', 'its video ends with it');
insert into public.stories (profile_id, image_url, audience) values (:'ann', :'base' || 'kept.jpg', 'everyone') returning id as kept \gset
insert into public.stories (profile_id, image_url, audience) values (:'ann', :'base' || 'posted.jpg', 'everyone') returning id as posted \gset
insert into public.stories (profile_id, image_url, audience) values (:'ann', :'base' || 'new.jpg', 'everyone') returning id as fresh \gset
insert into public.posts (author_id, body, audience, image_url) values (:'ann', 'same picture', 'public', :'base' || 'posted.jpg');
insert into public.story_highlights (profile_id, title) values (:'ann', 'Trip') returning id as h \gset
insert into public.story_highlight_items (highlight_id, story_id) values (:h, :kept);
select set_config('request.jwt.claim.sub', 'f1440000-0000-0000-0000-000000000002', true);
insert into public.messages (chat_id, sender_id, body, story_id) values ('f1440000-0000-4000-8000-0000000000aa', :'ben', 'wow', :film) returning id as msg \gset
select test.expect_error('select public.expire_stories()', 'permission denied');
select test.expect_error('select * from public.files_to_delete', 'permission denied');

reset role;
select test.ok((select story_ref->>'image_url' from public.messages where id = :msg) is not null, 'the reply shows the picture while the story lives');
delete from public.files_to_delete;
select public.expire_stories();
select test.ok((select count(*) from public.stories where profile_id = :'ann') = 4, 'nothing goes before its time');
update public.stories set expires_at = now() - interval '1 minute' where id in (:film, :kept, :posted);
select public.expire_stories();
select test.ok((select array_agg(id order by id) from public.stories where profile_id = :'ann') = array[:kept, :fresh]::bigint[], 'ended ones are gone; the kept and the new one stay');
select test.ok((select array_agg(n) from public.files_to_delete, unnest(names) n) = array[:'ann' || '/film.jpg'], 'only the picture nobody else uses is deleted');
select test.ok((select gone_at is not null from public.videos where name = :'v'), 'the video too');
select test.ok((select story_id is null and body = 'wow' and story_ref->>'image_url' is null and story_ref->>'text' = 'Story' from public.messages where id = :msg), 'the reply stays, without the picture');
-- not deleted yet at the storage: asked again, not for ever
update public.files_to_delete set created_at = now() - interval '2 hours';
select public.expire_stories();
select test.ok((select tries from public.files_to_delete) = 1, 'tried again');
update public.files_to_delete set created_at = now() - interval '2 hours', tries = 48;
select public.expire_stories();
select test.ok(not exists (select from public.files_to_delete), 'and given up in the end');
delete from public.story_highlight_items where story_id = :kept;
select public.expire_stories();
select test.ok(not exists (select from public.stories where id = :kept), 'taken out of the highlight: gone too');
rollback;
