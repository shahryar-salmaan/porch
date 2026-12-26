-- Update 135: "View as" on your own profile shows what other people really get.
\set ON_ERROR_STOP on
begin;
reset role;
insert into auth.users (id, email, raw_user_meta_data) values
 ('f1350000-0000-0000-0000-000000000001', 'v1@example.com', '{"username":"view_ann","display_name":"Ann","birth_date":"1999-01-01"}'),
 ('f1350000-0000-0000-0000-000000000002', 'v2@example.com', '{"username":"view_ben","display_name":"Ben","birth_date":"1999-01-01"}'),
 ('f1350000-0000-0000-0000-000000000003', 'v3@example.com', '{"username":"view_cat","display_name":"Cat","birth_date":"1999-01-01"}');
select id as ann from public.profiles where username = 'view_ann' \gset
select id as ben from public.profiles where username = 'view_ben' \gset
select id as cat from public.profiles where username = 'view_cat' \gset
insert into public.friendships (requester, addressee, status) values (:'ann', :'ben', 'accepted');
insert into public.profile_details (profile_id, visibility, current_city, work, hobbies, birthday, website, field_visibility) values
 (:'ann', 'friends', 'Dhaka', 'Designer', '{tea}', '1999-05-04', 'https://example.com', '{"work":"everyone","website":"only_me"}')
 on conflict (profile_id) do update set visibility = excluded.visibility, current_city = excluded.current_city, work = excluded.work,
   hobbies = excluded.hobbies, birthday = excluded.birthday, website = excluded.website, field_visibility = excluded.field_visibility;
update public.profiles set message_privacy = 'friends', friends_list_visibility = 'friends', follows_list_visibility = 'only_me' where id = :'ann';
alter table public.posts disable trigger user;
insert into public.posts (author_id, body, audience, created_at) values
 (:'ann', 'p public', 'public', now() - interval '9 min'), (:'ann', 'p friends', 'friends', now() - interval '8 min'),
 (:'ann', 'p me', 'only_me', now() - interval '7 min'), (:'ann', 'p ben', 'custom', now() - interval '6 min'),
 (:'cat', 'c public', 'public', now() - interval '5 min'), (:'cat', 'c friends', 'friends', now() - interval '4 min');
insert into public.posts (author_id, body, audience, hidden_from_profile, created_at) values (:'ann', 'p hidden', 'public', true, now() - interval '3 min');
insert into public.posts (author_id, body, audience, quote_of, created_at)
 select :'ann', 'p quote', 'public', id, now() - interval '2 min' from public.posts where body = 'c friends' and author_id = :'cat';
insert into public.post_audience (post_id, profile_id) select id, :'ben' from public.posts where body = 'p ben';
insert into public.profile_pins (profile_id, post_id) select :'ann', id from public.posts where body = 'p friends' and author_id = :'ann';
insert into public.reposts (profile_id, post_id) select :'ann', id from public.posts where author_id = :'cat';
alter table public.posts enable trigger user;
insert into public.stories (profile_id, text_body, audience) values (:'ann', 's all', 'everyone'), (:'ann', 's friends', 'friends'), (:'ann', 's close', 'close_friends');
insert into public.story_highlights (profile_id, title) values (:'ann', 'H') returning id as h \gset
insert into public.story_highlight_items (highlight_id, story_id) select :h, id from public.stories where profile_id = :'ann';

create function pg_temp.words(j jsonb) returns text language sql as
 $$ select coalesce(string_agg(x->>'body', ',' order by x->>'body'), '') from jsonb_array_elements(j) x $$;
create function pg_temp.about(p uuid) returns jsonb language sql as
 $$ select to_jsonb(a) from public.profile_about(p) a $$;
create temp table got (who text, about jsonb, stories int, posts text);
grant all on got to authenticated;

-- what they really get
select set_config('request.jwt.claim.sub', 'f1350000-0000-0000-0000-000000000002', true);
set local role authenticated;
insert into got select 'friend', pg_temp.about(:'ann'), (select story_count from public.profile_highlights(:'ann')), pg_temp.words(public.feed_posts_with_photos(p_author := :'ann'));
select set_config('request.jwt.claim.sub', 'f1350000-0000-0000-0000-000000000003', true);
insert into got select 'public', pg_temp.about(:'ann'), (select story_count from public.profile_highlights(:'ann')), pg_temp.words(public.feed_posts_with_photos(p_author := :'ann'));
select test.expect_error('select public.preview_check(''public'', null)', 'permission denied');

-- what the preview says
select set_config('request.jwt.claim.sub', 'f1350000-0000-0000-0000-000000000001', true);
select test.ok(public.profile_preview('public')->'about' = (select about from got where who = 'public'), 'About for anyone is the real one');
select test.ok(public.profile_preview('friend')->'about' = (select about from got where who = 'friend'), 'About for a friend is the real one');
select test.ok(public.profile_preview('person', :'ben')->'about' = (select about from got where who = 'friend'), 'About for Ben is the real one');
select test.ok((select about->>'work' = 'Designer' and about->>'current_city' = '' and about->>'website' = '' from got where who = 'public'), 'and it hides things');
select test.ok((public.profile_preview('public')#>>'{highlights,0,story_count}')::int = (select stories from got where who = 'public'), 'highlights for anyone');
select test.ok((public.profile_preview('person', :'ben')#>>'{highlights,0,story_count}')::int = (select stories from got where who = 'friend'), 'highlights for Ben');
select test.ok((public.profile_preview('friend')#>>'{highlights,0,story_count}')::int = 2, 'a plain friend is not a close friend');
select test.ok(pg_temp.words(public.profile_preview_posts('public')->'posts') = (select posts from got where who = 'public'), 'posts for anyone are the real ones');
select test.ok((select posts from got where who = 'public') = 'p public,p quote', 'only public ones');
select test.ok(pg_temp.words(public.profile_preview_posts('person', :'ben')->'posts') || ',' || (public.profile_preview_posts('person', :'ben')#>>'{pinned,body}') = 'p ben,p public,p quote,p friends', 'Ben: also his own, the pinned one first');
select test.ok((select posts from got where who = 'friend') = 'p ben,p friends,p public,p quote', 'as Ben really sees it');
select test.ok(pg_temp.words(public.profile_preview_posts('friend')->'posts') = 'p public,p quote', 'a plain friend: not the ones for picked people');
select test.ok(public.profile_preview_posts('public')->'pinned' = 'null', 'a pinned post they may not see is not there');
select test.ok(pg_temp.words(public.profile_preview_posts('friend')->'reposts') = 'c public,p quote', 'reposts and quotes (149): only what anyone may see');
select test.ok((select bool_and((x->>'quote_hidden')::boolean = (x->>'body' = 'p quote')) from jsonb_array_elements(public.profile_preview_posts('friend')->'reposts') x), 'there too, a quoted post that is not public is hidden');
select test.ok((select bool_and((x->>'quote_hidden')::boolean = (x->>'body' = 'p quote')) from jsonb_array_elements(public.profile_preview_posts('public')->'posts') x), 'a quoted post that is not public is hidden');
select test.ok(pg_temp.words(public.profile_preview_posts('public', null, now() - interval '5 min')->'posts') = 'p public', 'the next page');
select test.ok((public.profile_preview('public')->>'message')::boolean = false and (public.profile_preview('friend')->>'message')::boolean
  and not (public.profile_preview('public')->>'friends_list')::boolean and (public.profile_preview('friend')->>'friends_list')::boolean
  and not (public.profile_preview('friend')->>'follows_list')::boolean, 'message and lists');
-- a person who isn't your friend: never an answer
select test.expect_error(format('select public.profile_preview(''person'', %L)', :'cat'), 'not_allowed');
select test.expect_error(format('select public.profile_preview_posts(''person'', %L)', :'cat'), 'not_allowed');
select test.expect_error('select public.profile_preview(''person'')', 'not_allowed');
select test.expect_error('select public.profile_preview(''boss'')', 'not_allowed');

-- a private profile
reset role;
update public.profiles set is_private = true where id = :'ann';
set local role authenticated;
select test.ok((public.profile_preview('public')->>'can_see')::boolean = false and public.profile_preview('public')->'about' = 'null'
  and public.profile_preview('public')->'highlights' = '[]' and public.profile_preview_posts('public')->'posts' = '[]', 'private: a stranger sees nothing');
select test.ok((public.profile_preview('friend')->>'can_see')::boolean and pg_temp.words(public.profile_preview_posts('friend')->'posts') = 'p public,p quote', 'private: friends still do');
set local role anon;
select test.expect_error('select public.profile_preview(''public'')', 'permission denied');
rollback;
