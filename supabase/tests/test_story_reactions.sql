-- 094: reactions on stories.
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_bob from public.profiles where username = 'bob' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_carol from public.profiles where username = 'carol' \gset
delete from public.blocks where blocker in (:'p_bob', :'p_alice', :'p_carol') and blocked in (:'p_bob', :'p_alice', :'p_carol');
delete from public.friendships where :'p_bob' in (requester, addressee) and (:'p_alice' in (requester, addressee) or :'p_carol' in (requester, addressee));
insert into public.friendships (requester, addressee, status) values (:'p_bob', :'p_alice', 'accepted'), (:'p_bob', :'p_carol', 'accepted');
update public.profiles set is_private = false where id = :'p_bob';

set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.close_friends (owner_id, friend_id) values (public.me(), :'p_alice');
insert into public.stories (profile_id, text_body, audience) values (public.me(), 'For everyone I know', 'friends') returning id as open \gset
insert into public.stories (profile_id, text_body, audience) values (public.me(), 'Close friends only', 'close_friends') returning id as closed \gset
select test.expect_error(format('insert into public.story_reactions (story_id, profile_id, emoji) values (%s, %L, %L)', :open, :'p_bob', '🔥'), 'row-level security');

-- alice reacts, changes her mind, and can't pretend to be carol
select set_config('request.jwt.claim.sub', :'alice', false);
insert into public.story_reactions (story_id, profile_id, emoji) values (:open, public.me(), '❤️');
insert into public.story_reactions (story_id, profile_id, emoji) values (:open, public.me(), '🔥')
  on conflict (story_id, profile_id) do update set story_id = excluded.story_id, profile_id = excluded.profile_id, emoji = excluded.emoji;
select test.ok((select emoji from public.story_reactions where story_id = :open and profile_id = :'p_alice') = '🔥', 'a second reaction replaces the first');
select test.expect_error(format('insert into public.story_reactions (story_id, profile_id, emoji) values (%s, %L, %L)', :open, :'p_carol', '🔥'), 'row-level security');
select test.expect_error(format('update public.story_reactions set emoji = %L where story_id = %s', 'hello', :open), 'story_reactions_emoji_check');

-- carol: not a close friend, so that story is out of reach; and she never sees alice's reaction
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format('insert into public.story_reactions (story_id, profile_id, emoji) values (%s, public.me(), %L)', :closed, '🔥'), 'row-level security');
select test.ok(not exists (select 1 from public.story_reactions where story_id = :open), 'other viewers do not see who reacted');
insert into public.story_reactions (story_id, profile_id, emoji) values (:open, public.me(), '😂');
delete from public.story_reactions where story_id = :open;

-- bob sees what is left: alice's only
select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((select count(*) from public.story_reactions where story_id = :open) = 1, 'the owner sees reactions; taking yours back leaves the others');
delete from public.story_reactions where story_id = :open;
select test.ok((select count(*) from public.story_reactions where story_id = :open) = 1, 'the owner cannot remove someone else''s reaction');

-- a story that ended can't be reacted to
reset role;
update public.stories set expires_at = now() - interval '1 hour' where id = :open;
set role authenticated;
select set_config('request.jwt.claim.sub', :'carol', false);
select test.expect_error(format('insert into public.story_reactions (story_id, profile_id, emoji) values (%s, public.me(), %L)', :open, '🔥'), 'row-level security');
reset role;
set role anon;
select test.expect_error('select 1 from public.story_reactions', 'permission denied');
reset role;
rollback;
