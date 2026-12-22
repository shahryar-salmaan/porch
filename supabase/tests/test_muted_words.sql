-- 060: muted words are private, tidy, and limited.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.muted_words (owner_id, word) values (public.me(), 'spoiler');
select test.expect_error(format('insert into public.muted_words (owner_id, word) values (%L, %L)', :'p_bob', 'Shouting'), 'check constraint');
insert into public.muted_words (owner_id, word) select public.me(), 'word' || g from generate_series(1, 99) g;
select test.expect_error(format('insert into public.muted_words (owner_id, word) values (%L, %L)', :'p_bob', 'one too many'), 'row-level security');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(not exists (select 1 from public.muted_words where owner_id = :'p_bob'), 'nobody else can read your list');
select test.expect_error(format('insert into public.muted_words (owner_id, word) values (%L, %L)', :'p_bob', 'sneaky'), 'row-level security');
reset role;
rollback;
