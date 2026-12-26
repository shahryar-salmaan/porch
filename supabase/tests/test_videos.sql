-- 139: videos with a last day, limits, and the owner's cleanup.
\set ON_ERROR_STOP on
begin;
reset role;
insert into auth.users (id, email, raw_user_meta_data) values
 ('f1390000-0000-0000-0000-000000000001', 'v1@example.com', '{"username":"vid_ann","display_name":"Ann","birth_date":"1999-01-01"}'),
 ('f1390000-0000-0000-0000-000000000002', 'v2@example.com', '{"username":"vid_ben","display_name":"Ben","birth_date":"1999-01-01"}'),
 ('f1390000-0000-0000-0000-000000000003', 'v3@example.com', '{"username":"vid_cat","display_name":"Cat","birth_date":"1999-01-01"}');
select id as ann from public.profiles where username = 'vid_ann' \gset
select id as ben from public.profiles where username = 'vid_ben' \gset
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
insert into public.chats (id, kind) values ('f1390000-0000-4000-8000-0000000000aa', 'group');
\set chat f1390000-0000-4000-8000-0000000000aa
insert into public.chat_members (chat_id, profile_id) values (:'chat', :'ann'), (:'chat', :'ben') on conflict do nothing;
select :'ann' || '/1-a.mp4' as v1, 'https://x.supabase.co/storage/v1/object/public/photos/' || :'ann' || '/1-a.jpg' as cover,
  :'ann' || '/' || :'chat' || '/1-a.mp4' as c1, 'chat-media/' || :'ann' || '/' || :'chat' || '/1-a.jpg' as ccover \gset
select jsonb_build_object('name', :'v1', 'seconds', 12.4, 'w', 720, 'h', 1280, 'until', '2099-01-01') as j1, jsonb_build_object('name', :'c1', 'seconds', 5, 'w', 720, 'h', 1280) as cj1 \gset

select set_config('request.jwt.claim.sub', 'f1390000-0000-0000-0000-000000000001', true);
set local role authenticated;
select test.ok((public.my_video_room()->>'posts_left')::int = 3 and (public.my_video_room()->>'allowed')::boolean, 'three a day');
select test.ok(public.file_add('videos', :'v1', 11 * 1048576, 'video/mp4') = 'big', 'ten megabytes at most');
select test.ok(public.file_add('videos', :'v1', 1000, 'text/html') = 'type' and public.file_add('photos', :'v1', 1000, 'video/mp4') = 'type', 'only mp4, only in its place');
select test.ok(public.file_add('videos', :'ben' || '/1-a.mp4', 1000, 'video/mp4') = 'no', 'not in another folder');
select test.ok(public.file_add('videos', :'v1', 5000000, 'video/mp4') = 'ok', 'own video');
select test.ok(public.file_add('videos', :'v1', 5000, 'video/mp4') = 'no', 'a name is used once');
select test.expect_error(format('insert into public.posts (author_id, body, audience, video) values (%L, %L, %L, %L)', :'ann', 'x', 'public', :'j1'), 'video_bad');
insert into public.posts (author_id, body, audience, image_url, video) values (:'ann', 'my video', 'public', :'cover', :'j1') returning id as post, video as saved \gset
select test.ok((:'saved'::jsonb->>'until')::timestamptz between now() + interval '89 days' and now() + interval '91 days' and :'saved'::jsonb->>'seconds' = '12', 'the database writes the last day');
select test.ok(public.feed_posts_with_photos(p_post := :post)->0->'video'->>'name' = :'v1', 'the feed carries it');
select test.expect_error(format('insert into public.posts (author_id, body, audience, image_url, video) values (%L, %L, %L, %L, %L)', :'ann', 'again', 'public', :'cover', :'j1'), 'video_bad');
select test.expect_error(format('update public.posts set video = null where id = %s', :post), 'permission denied');
select test.ok(public.file_add('videos', :'ann' || '/2.mp4', 1000, 'video/mp4') = 'ok' and public.file_add('videos', :'ann' || '/3.mp4', 1000, 'video/mp4') = 'ok', 'two more');
select test.ok(public.file_add('videos', :'ann' || '/4.mp4', 1000, 'video/mp4') = 'video_limit', 'not a fourth');
select test.ok(public.file_add('chat-media', :'c1', 1000, 'video/mp4') = 'ok' and public.file_add('photos', :'ann' || '/p.jpg', 1000, 'image/jpeg') = 'ok', 'chats and photos count apart');
insert into public.messages (chat_id, sender_id, body, image_url, video) values (:'chat', :'ann', '', :'ccover', :'cj1') returning id as msg \gset
select test.expect_error('select * from public.videos', 'permission denied');
select test.expect_error('select public.expire_videos()', 'permission denied');
select test.expect_error('select public.owner_videos()', 'not_allowed');
select test.expect_error('select public.owner_videos_clean(p_do := true)', 'not_allowed');

select set_config('request.jwt.claim.sub', 'f1390000-0000-0000-0000-000000000002', true);
select test.ok(public.file_open(array[:'c1']) = array[:'c1'], 'someone in the chat opens it');
select test.expect_error(format('insert into public.posts (author_id, body, audience, image_url, video) values (%L, %L, %L, %L, %L)', :'ben', 'not mine', 'public', replace(:'cover', :'ann', :'ben'),
  jsonb_build_object('name', :'ann' || '/2.mp4', 'seconds', 5, 'w', 720, 'h', 720)), 'video_bad');
select set_config('request.jwt.claim.sub', 'f1390000-0000-0000-0000-000000000003', true);
select test.ok(public.file_open(array[:'c1']) = '{}', 'a stranger does not');
set local role anon;
select test.ok(public.videos_gone(array[:'v1', :'c1', 'x/y.mp4']) = array['x/y.mp4'], 'the helper hears only what may go');
reset role;

-- deleting a message ends its video; the words of a post can change without touching it
select set_config('request.jwt.claim.sub', 'f1390000-0000-0000-0000-000000000001', true);
set local role authenticated;
update public.messages set deleted_at = now() where id = :msg;
update public.posts set body = 'new words' where id = :post;
select test.ok((select video->>'name' from public.posts where id = :post) = :'v1' and (select video from public.messages where id = :msg) is null, 'kept, and gone');
select test.ok(public.videos_gone(array[:'v1', :'c1']) = array[:'c1'], 'its file may go');
reset role;
select test.ok(not exists (select from public.stored_files where name = :'c1') and exists (select from public.stored_files where name = :'v1'), 'the space is free again');

-- the last day
update public.videos set expires_at = now() - interval '1 minute' where name = :'ann' || '/2.mp4';
select public.expire_videos();
select test.ok(public.videos_gone(array[:'ann' || '/2.mp4', :'ann' || '/3.mp4']) = array[:'ann' || '/2.mp4'], 'ended by itself');

-- the owner's page: only the owner role
set local role authenticated;
select set_config('request.jwt.claim.sub', :'adam', true);
select test.expect_error('select public.owner_videos()', 'not_allowed');
select test.expect_error($$select public.admin_set_rule('videos.post_days', 10)$$, 'not_allowed');
select set_config('request.jwt.claim.sub', :'owner', true);
select test.ok((public.owner_videos()->'places'->'posts'->>'count')::int = 2 and public.owner_videos()->'biggest'->0->>'name' = :'v1' and (public.owner_videos()->'people'->0->>'count')::int = 2, 'totals');
select test.ok((public.owner_videos_clean('posts', 0, 1)->>'count')::int = 1 and (public.owner_videos_clean('posts', 30)->>'count')::int = 0, 'counting first deletes nothing');
select test.ok(public.owner_videos_clean('posts', 0, 1, p_do := true)->'names' = jsonb_build_array(:'v1'), 'cleaned');
select test.ok(public.videos_gone(array[:'v1', :'ann' || '/3.mp4']) = array[:'v1'], 'only the big one');
select test.expect_error($$select public.admin_set_rule('videos.room_gb', 50)$$, 'out_of_range');
select public.admin_set_rule('videos.on', 0);
reset role;
select test.ok((select count(*) from public.audit_log where action in ('videos.clean', 'rule.set')) >= 2, 'written down');
set local role authenticated;
select set_config('request.jwt.claim.sub', 'f1390000-0000-0000-0000-000000000003', true);
select test.ok(public.file_add('videos', (select public.me()) || '/1.mp4', 1000, 'video/mp4') = 'video_off', 'switched off');
reset role;
delete from public.posts where id = :post;
rollback;
