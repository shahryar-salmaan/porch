-- 069: sticker collections are private and only hold sticker pictures.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.my_stickers (profile_id, url) values (:'p_bob', 'https://abc.supabase.co/storage/v1/object/public/photos/' || :'p_carol' || '/stickers/1-2.webp');
select test.ok((select count(*) from public.my_stickers) = 1, 'you can save a sticker, also one someone else made');
select test.expect_error(format($$insert into public.my_stickers (profile_id, url) values (%L, 'https://evil.example.com/x.webp')$$, :'p_bob'), 'check constraint');
select test.expect_error(format($$insert into public.my_stickers (profile_id, url) values (%L, 'https://abc.supabase.co/storage/v1/object/public/photos/%s/stickers/9.webp')$$, :'p_carol', :'p_carol'), 'row-level security');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from public.my_stickers) = 0, 'nobody else sees your stickers');
reset role;
rollback;
