-- Exercises authenticated access alongside the legacy single-photo paths.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
select public.create_group('Gallery test', array[(select id from public.profiles where username = 'alice')]) as room \gset
select public.me()::text || '/' || :'room' || '/' as folder \gset
select 'https://test.supabase.co/storage/v1/object/public/photos/' || public.me() || '/' as post_folder \gset
insert into storage.objects(bucket_id, name) values
  ('chat-media', :'folder' || 'a.jpg'), ('chat-media', :'folder' || 'b.gif'),
  ('chat-media', :'folder' || 'c.webp'), ('chat-media', :'folder' || 'unattached.jpg');
insert into public.messages(chat_id, sender_id, body, image_url, additional_image_urls)
values (:'room', public.me(), 'album caption', 'chat-media/' || :'folder' || 'a.jpg',
  array['chat-media/' || :'folder' || 'b.gif', 'chat-media/' || :'folder' || 'c.webp'])
returning id as message \gset

select test.expect_error(format(
  'insert into public.messages(chat_id,sender_id,body,image_url,additional_image_urls) values (%L,public.me(),%L,%L,%L)',
  :'room', 'invalid album', 'chat-media/' || :'folder' || 'a.jpg', array['chat-media/other/chat/image.jpg']),
  'messages_photo_gallery_check');
select test.expect_error(format(
  'insert into public.messages(chat_id,sender_id,body,image_url,additional_image_urls) values (%L,public.me(),%L,%L,%L)',
  :'room', 'oversized album', 'chat-media/' || :'folder' || 'a.jpg',
  array(select 'chat-media/' || :'folder' || 'extra-' || i || '.jpg' from generate_series(1, 10) i)),
  'messages_photo_gallery_check');

insert into public.posts(author_id, body, image_url, additional_image_urls, audience)
values (public.me(), '', :'post_folder' || 'one.jpg',
        array[:'post_folder' || 'two.gif', :'post_folder' || 'three.webp'], 'only_me')
returning id as post \gset
select test.ok(public.feed_posts_with_photos(p_post := :post) -> 0 -> 'additional_image_urls' =
  to_jsonb(array[:'post_folder' || 'two.gif', :'post_folder' || 'three.webp']), 'post photos keep selection order');
select test.ok((select image_url from public.feed_posts(p_post := :post)) = :'post_folder' || 'one.jpg',
  'legacy feed still returns the first photo');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok((select count(*) from storage.objects where bucket_id = 'chat-media' and name like :'folder' || '%') = 3,
  'recipient can read every attached photo, and cannot read an unattached upload');
select test.ok(public.feed_posts_with_photos(p_post := :post) = '[]'::jsonb, 'private post gallery is hidden');

savepoint before_clear;
select public.clear_chat(:'room');
select test.ok(not exists(select from storage.objects where bucket_id = 'chat-media' and name like :'folder' || '%'),
  'clearing the chat also hides its gallery files');
rollback to before_clear;

select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists(select from public.messages where id = :message), 'nonmember cannot read the gallery message');
select test.ok(not exists(select from storage.objects where bucket_id = 'chat-media' and name like :'folder' || '%'),
  'nonmember cannot read the gallery files');

select set_config('request.jwt.claim.sub', :'bob', false);
update public.messages set body = 'edited caption' where id = :message;
select test.ok((select cardinality(additional_image_urls) from public.messages where id = :message) = 2,
  'caption edit keeps additional photos');
update public.messages set deleted_at = now() where id = :message;
select test.ok((select cardinality(additional_image_urls) from public.messages where id = :message) = 0,
  'unsending clears additional photos');

select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists(select from storage.objects where bucket_id = 'chat-media' and name like :'folder' || '%'),
  'recipient loses file access after unsending');

rollback;
