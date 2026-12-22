-- 055: hashtags.
begin;
select test.ok(public.hashtags_in('Go #Tigers! #বাংলাদেশ। #1 x#y #tigers') @> array['tigers', 'বাংলাদেশ']
  and cardinality(public.hashtags_in('Go #Tigers! #বাংলাদেশ। #1 x#y #tigers')) = 2, 'finds English and Bangla tags once each');
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.posts (author_id, body) values (public.me(), 'Match day #TagTest055');
insert into public.posts (author_id, body, audience) values (public.me(), 'Secret #TagTest055', 'only_me');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(jsonb_array_length(public.tag_posts('#tagtest055')) = 1, 'a tag shows only posts you may see');
select test.ok(not exists (select 1 from public.trending_tags() where tag = 'tagtest055'), 'one person cannot make a tag trend');
insert into public.posts (author_id, body) values (public.me(), 'Me too #tagtest055');
select test.ok(exists (select 1 from public.trending_tags() where tag = 'tagtest055' and people = 2), 'two people make it trend');
reset role;
rollback;
