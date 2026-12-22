-- 092: favourite stickers are private, only hold stickers, and stop at 100.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.favourite_stickers (profile_id, sticker) values (:'p_bob', 'mishti-hi'),
  (:'p_bob', 'https://abc.supabase.co/storage/v1/object/public/photos/' || :'p_carol' || '/stickers/1-2.webp');
select test.ok((select count(*) from public.favourite_stickers) = 2, 'a Porch sticker and a sticker picture can both be favourites');
select test.expect_error(format($$insert into public.favourite_stickers (profile_id, sticker) values (%L, 'https://evil.example.com/x.webp')$$, :'p_bob'), 'check constraint');
select test.expect_error(format($$insert into public.favourite_stickers (profile_id, sticker) values (%L, 'mishti-hi')$$, :'p_bob'), 'duplicate key');
select test.expect_error(format($$insert into public.favourite_stickers (profile_id, sticker) values (%L, 'mishti-hi')$$, :'p_carol'), 'row-level security');
insert into public.favourite_stickers (profile_id, sticker) select :'p_bob', 'test-' || n from generate_series(1, 98) n;
select test.expect_error(format($$insert into public.favourite_stickers (profile_id, sticker) values (%L, 'mishti-love')$$, :'p_bob'), 'too_many_favourite_stickers');
delete from public.favourite_stickers where sticker = 'mishti-hi';
select test.ok((select count(*) from public.favourite_stickers) = 99, 'you can take a favourite off');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from public.favourite_stickers) = 0, 'nobody else sees your favourites');
delete from public.favourite_stickers;
reset role;
select test.ok((select count(*) from public.favourite_stickers where profile_id = :'p_bob') = 99, 'nobody else can remove them');
select test.ok(not has_table_privilege('anon', 'public.favourite_stickers', 'select'), 'signed-out visitors have no access');
rollback;
