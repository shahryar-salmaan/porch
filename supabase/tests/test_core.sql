-- Security and behaviour tests for Porch's database. Run with tests/run.sh.
-- Each "as <user>" block switches to that account exactly as the apps do
-- (role "authenticated" plus the account id), so row level security applies.
\set ON_ERROR_STOP 1
\set QUIET 1
\pset tuples_only on
\pset format unaligned
set client_min_messages = warning;

create schema if not exists test;
grant usage on schema test to authenticated, anon;
create or replace function test.expect_error(p_sql text, p_pattern text)
returns void language plpgsql as $$
declare failed boolean := false;
begin
  begin
    execute p_sql;
  exception when others then
    failed := true;
    if sqlerrm !~* p_pattern then
      raise exception 'wrong error for [%]: "%" (expected /%/)', p_sql, sqlerrm, p_pattern;
    end if;
  end;
  if not failed then raise exception 'expected error /%/ but [%] worked', p_pattern, p_sql; end if;
end;
$$;
grant execute on function test.expect_error(text, text) to authenticated, anon;
create or replace function test.ok(p boolean, p_what text) returns void language plpgsql as $$
begin
  if not coalesce(p, false) then raise exception 'FAILED: %', p_what; end if;
end;
$$;
grant execute on function test.ok(boolean, text) to authenticated, anon;

select id as owner from auth.users where email = 'owner@test' \gset
select id as adam  from auth.users where email = 'adam@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as bob   from auth.users where email = 'bob@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
select id as p_owner from public.profiles where username = 'shahryar' \gset
select id as p_adam  from public.profiles where username = 'adam' \gset
select id as p_alice from public.profiles where username = 'alice' \gset
select id as p_bob   from public.profiles where username = 'bob' \gset
select id as p_carol from public.profiles where username = 'carol' \gset

\echo '1. upgrade kept data and turned old admins into staff'
select test.ok((select role from public.staff_roles where owner_id = :'owner') = 'owner', 'founder admin became owner');
select test.ok((select role from public.staff_roles where owner_id = :'adam') = 'admin', 'other admin became admin');
select test.ok((select count(*) from public.posts) = 1, 'old post kept');
select test.ok(to_regclass('public.invite_codes') is null and to_regclass('public.archived_invite_codes') is not null, 'invites archived');

\echo '2. public sign-up without invite codes'
insert into auth.users (email, raw_user_meta_data) values ('dave@test', '{"username":"dave","display_name":"Dave"}');
-- these stand for people who joined a while ago (migration 066 gives brand-new accounts lower limits)
update auth.users set created_at = now() - interval '30 days';
select test.ok(exists (select 1 from public.profiles where username = 'dave'), 'dave signed up without a code');
select test.expect_error($$insert into auth.users (email, raw_user_meta_data) values ('x@test', '{"username":"dave"}')$$, 'username_taken');
select test.expect_error($$insert into auth.users (email, raw_user_meta_data) values ('y@test', '{"username":"no"}')$$, 'bad_username');
select test.expect_error($$insert into auth.users (email, raw_user_meta_data) values ('z@test', '{"username":"sneakybot"}')$$, 'bad_username');
insert into auth.users (email) values ('emma.r@test');
select test.ok(exists (select 1 from public.profiles where username ~ '^emmar[0-9]{5}$'), 'username made from email when none given');
set role anon;
select test.ok(public.username_status('alice') = 'taken' and public.username_status('fresh.name') = 'ok', 'anon can check usernames');
select test.expect_error($$select * from public.archived_invite_codes$$, 'permission denied');
reset role;

\echo '3. friend requests never error on double taps'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.expect_error($$select * from public.archived_invite_codes$$, 'permission denied');
select test.ok(public.send_friend_request((select id from public.profiles where username = 'bob')) = 'following', 'first tap');
select test.ok(public.send_friend_request((select id from public.profiles where username = 'bob')) = 'following', 'second tap is harmless');
select test.ok(public.friend_state((select id from public.profiles where username = 'bob')) = 'none', 'one follow is not friendship');
select test.expect_error($$select public.send_friend_request(public.me())$$, 'not_allowed');
-- the raw insert is still protected by the unique key (the apps no longer use it)
select test.expect_error($$insert into public.friendships (requester, addressee) values (public.me(), (select id from public.profiles where username = 'bob'))$$, 'permission denied');
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'p_bob' and kind = 'follow') = 1, 'one notification only');
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok(public.friend_state((select id from public.profiles where username = 'alice')) = 'none', 'no separate friend request');
-- bob tapping "Add friend" on alice accepts her request
select test.ok(public.send_friend_request((select id from public.profiles where username = 'alice')) = 'friends', 'crossing request accepts');
select test.ok(public.respond_friend_request((select id from public.profiles where username = 'alice'), true) = 'friends', 'accept again harmless');
select test.ok((select count(*) from public.friend_lists() where relation = 'friends') = 1, 'friend list');
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'p_alice' and kind = 'follow') = 1, 'follow back notification');
-- cancel then re-send: still one notification
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select public.send_friend_request((select id from public.profiles where username = 'bob'));
select public.remove_friend((select id from public.profiles where username = 'bob'));
select public.send_friend_request((select id from public.profiles where username = 'bob'));
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'p_bob' and actor_id = :'p_carol' and kind = 'friend_request') = 0, 'no legacy friend request');

\echo '4. staff permissions are enforced by the database'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.expect_error($$select public.admin_overview()$$, 'not_allowed');
select test.expect_error($$select * from public.admin_users()$$, 'not_allowed');
select test.expect_error($$insert into public.staff_roles (owner_id, role) values (auth.uid(), 'owner')$$, 'permission denied');
select test.expect_error($$update public.profiles set is_admin = true where id = public.me()$$, 'permission denied');
select test.expect_error($$select public.set_staff_role(public.me(), 'admin')$$, 'cannot_change_own_role');
select test.expect_error($$select public.set_staff_role((select id from public.profiles where username = 'bob'), 'moderator')$$, 'not_allowed');
select test.ok(not public.is_admin() and public.staff_role() is null, 'alice is not staff');
select test.ok((select count(*) from public.audit_log) = 0, 'alice cannot read the audit log');
select test.ok((select count(*) from public.staff_roles) = 0, 'alice cannot list staff');
reset role;

select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select test.expect_error($$select public.set_staff_role((select id from public.profiles where username = 'bob'), 'admin')$$, 'not_allowed');
select public.set_staff_role((select id from public.profiles where username = 'carol'), 'moderator');
select test.ok((select (public.admin_overview() ->> 'accounts')::int) >= 6, 'admin sees stats');
select test.ok((select email from public.admin_users('alice') limit 1) = 'alice@test', 'admin sees emails');
select test.expect_error($$select public.ban_profile_owner((select id from public.profiles where username = 'shahryar'), 'x')$$, 'not_allowed');
reset role;

select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select public.set_staff_role((select id from public.profiles where username = 'dave'), 'admin');
select public.set_staff_role((select id from public.profiles where username = 'dave'), null);
select test.ok((select count(*) from public.staff_roles) = 3, 'owner sees staff');
select test.ok((select count(*) from public.staff_list()) = 3, 'staff list');
reset role;

-- carol is now a moderator
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.posts (author_id, body, audience) values (public.me(), 'Bob friends-only secret', 'friends');
insert into public.posts (author_id, body) values (public.me(), 'Bob public spam');
insert into public.reports (reporter, post_id, reason, category)
  values (public.me(), (select id from public.posts where body = 'Hello from before the upgrade'), 'test', 'spam');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok(public.staff_role() = 'moderator' and not public.is_admin(), 'carol is moderator, not admin');
select test.ok((select count(*) from public.mod_reports()) = 1, 'moderator sees the queue');
select test.ok((select count(*) from public.admin_users('', 'all', 50, 0) where email is not null) = 0, 'moderators see no emails');
select test.expect_error($$select public.ban_profile_owner((select id from public.profiles where username = 'alice'), 'x')$$, 'not_allowed');
select test.expect_error($$select public.suspend_profile_owner((select id from public.profiles where username = 'adam'), 'x', 2)$$, 'not_allowed');
select test.expect_error($$select public.set_staff_role((select id from public.profiles where username = 'bob'), 'support')$$, 'not_allowed');
select test.expect_error($$select public.review_verification(1, true)$$, 'not_allowed');
select test.ok((select count(*) from public.audit_log) = 0, 'moderators cannot read the audit log');
select public.resolve_report((select id from public.mod_reports() limit 1), 'remove', 'spam');
select test.ok((select count(*) from public.mod_reports()) = 0, 'report closed');
select public.suspend_profile_owner((select id from public.profiles where username = 'alice'), 'cool off', 1);
reset role;
select test.ok(not exists (select 1 from public.posts where body = 'Hello from before the upgrade'), 'post removed');
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.ok(public.is_banned(), 'alice suspended');
select test.expect_error($$insert into public.posts (author_id, body) values (public.me(), 'while suspended')$$, 'row-level security');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select public.unban_profile_owner((select id from public.profiles where username = 'alice'));
reset role;
select test.ok((select count(*) from public.audit_log where action in ('report.remove', 'user.suspended', 'user.unbanned', 'staff.role_changed')) >= 5, 'actions audited');

\echo '5. verification: request, status, no self-approval'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.expect_error($$select public.request_verification('creator', 'short')$$, 'note_required');
select test.expect_error($$select public.request_verification('creator', 'I am Alice, a real person', 'not a link')$$, 'bad_link');
select public.request_verification('creator', 'I am Alice, a real person', 'https://example.com/alice');
select test.expect_error($$select public.request_verification('creator', 'I am Alice, a real person')$$, 'pending');
select test.ok((select status from public.verification_requests where profile_id = public.me()) = 'pending', 'alice sees her status');
reset role;
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select public.request_verification('creator', 'Adam the admin wants a tick', 'https://example.com/adam');
select test.ok((select count(*) from public.verification_queue()) = 2, 'queue');
select test.ok((select is_mine from public.verification_queue() where username = 'adam'), 'own request marked');
select test.expect_error($$select public.review_verification((select id from public.verification_queue() where username = 'adam'), true)$$, 'cannot_review_own');
select test.expect_error($$select public.set_verified(public.me(), 'person')$$, 'cannot_review_own');
select public.review_verification((select id from public.verification_queue() where username = 'alice'), false, 'Please add a link to a public profile');
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'p_alice' and kind = 'verify_declined') = 1, 'decline notified');
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.ok((select decline_reason from public.verification_requests where profile_id = public.me()) like 'Please add%', 'reason visible');
select test.expect_error($$select public.request_verification('creator', 'I am Alice, a real person')$$, 'too_soon');
reset role;
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select public.review_verification((select id from public.verification_queue() where username = 'adam'), true);
select public.request_verification('creator', 'The owner of Porch asks too', 'https://example.com/me');
select public.review_verification((select id from public.verification_queue() where username = 'shahryar'), true);
reset role;
select test.ok((select verified from public.profiles where username = 'adam') = 'creator', 'adam verified by owner');
select test.ok((select verified from public.profiles where username = 'shahryar') = 'creator', 'owner may approve own (logged)');
select test.ok(exists (select 1 from public.audit_log where action = 'verification.approved' and (details ->> 'self')::boolean), 'self approval logged');

\echo '6. mentions resolve to real profiles that can see the post'
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.posts (author_id, body) values (public.me(), 'Hi @alice and @Nobody_here, email bob@alice.com, and @bob');
insert into public.posts (author_id, body, audience) values (public.me(), 'Secret for friends @carol', 'friends');
reset role;
select test.ok((select count(*) from public.mentions m join public.posts p on p.id = m.post_id where p.body like 'Hi @alice%') = 1, 'only alice is mentioned');
select test.ok((select count(*) from public.notifications where user_id = :'p_alice' and kind = 'mention') = 1, 'alice notified');
select test.ok((select count(*) from public.mentions where mentioned = :'p_carol') = 0, 'carol cannot see friends-only post: no mention');
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
insert into public.comments (post_id, author_id, body) values ((select id from public.posts where body like 'Hi @alice%'), public.me(), 'thanks @bob and @dave');
select test.ok((select count(*) from public.mention_suggestions('bo')) = 1, 'suggestions');
reset role;
select test.ok((select count(*) from public.notifications where user_id = (select id from public.profiles where username = 'dave') and kind = 'mention') = 1, 'comment mention');
select test.ok((select count(*) from public.notifications where user_id = :'p_bob' and kind = 'mention') = 0, 'post author gets comment, not also mention');
select test.ok((select count(*) from public.notifications where user_id = :'p_bob' and kind = 'comment') = 1, 'comment notification');
-- group chat mention
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select public.create_group('Test group', array[(select id from public.profiles where username = 'alice')]) as chat \gset
insert into public.messages (chat_id, sender_id, body) values (:'chat', public.me(), 'hey @alice @carol');
begin;
insert into storage.objects(bucket_id,name) values ('chat-media',public.me()::text||'/'||:'chat'||'/file.jpg');
insert into public.messages(chat_id,sender_id,body,image_url)
values (:'chat',public.me(),'','chat-media/'||public.me()::text||'/'||:'chat'||'/file.jpg');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.ok(exists(select from storage.objects where bucket_id='chat-media'),'recipient reads private attachment');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok(not exists(select from storage.objects where bucket_id='chat-media'),'stranger cannot read private attachment');
rollback;
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'p_alice' and kind = 'mention' and chat_id = :'chat') = 1, 'group mention');
select test.ok((select count(*) from public.notifications where user_id = :'p_carol' and kind = 'mention') = 0, 'non-member not notified');

\echo '7. search respects privacy'
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok((select count(*) from public.search_all('bob', 'people')) = 1, 'finds bob');
select test.ok((select count(*) from public.search_all('secret', 'posts')) = 0, 'carol cannot find friends-only posts');
select test.ok((select count(*) from public.search_all('spam', 'all')) = 1, 'finds public post');
select test.ok((select count(*) from public.search_all('50%_', 'all')) = 0, 'wildcards are escaped');
insert into public.blocks (blocker, blocked) values (public.me(), (select id from public.profiles where username = 'bob'));
select test.ok((select count(*) from public.search_all('bob', 'all')) = 0, 'blocked people and their posts are hidden');
select test.ok((select count(*) from public.feed_posts('for_you')) = 0 or not exists (select 1 from public.feed_posts('for_you') where author_username = 'bob'), 'feed hides blocked');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.ok((select count(*) from public.search_all('secret', 'posts')) = 2, 'friend alice can find both');
select test.ok((select count(*) from public.feed_posts('friends')) >= 2, 'friends feed');
select test.ok((select count(*) from public.feed_posts('following')) >= 2, 'following feed includes friends');
select test.ok((select like_count from public.feed_posts('for_you') limit 1) = 0, 'counts');
reset role;

\echo '8. notification settings'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
insert into public.notification_prefs (profile_id, reactions) values (public.me(), false);
insert into public.posts (author_id, body) values (public.me(), 'like me');
select test.expect_error($$insert into public.notification_prefs (profile_id) values ((select id from public.profiles where username = 'bob'))$$, 'row-level security');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.likes (post_id, user_id) values ((select id from public.posts where body = 'like me'), public.me());
select test.ok((select count(*) from public.notification_prefs) = 0, 'cannot read others settings');
reset role;
select test.ok((select count(*) from public.notifications where user_id = :'p_alice' and kind = 'like') = 0, 'likes muted');

\echo '9. push devices are private to their account'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select public.register_push_device('token-aaaaaaaaaaaaaaaaaaaaaaaa', 5, 'Pixel');
select public.register_push_device('token-aaaaaaaaaaaaaaaaaaaaaaaa', 6, 'Pixel');
select test.ok((select count(*) from public.push_devices) = 1, 'one row per phone');
select test.expect_error($$insert into public.push_devices (owner_id, token) values (auth.uid(), 'token-bbbbbbbbbbbbbbbbbbbbbbbbbbbb')$$, 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select count(*) from public.push_devices) = 0, 'bob cannot see alice phone');
select public.register_push_device('token-aaaaaaaaaaaaaaaaaaaaaaaa', 6, 'Pixel');
reset role;
select test.ok((select owner_id from public.push_devices) = :'bob', 'phone moved to bob after he signed in on it');

\echo '10. rate limits'
select set_config('request.jwt.claim.sub', (select id::text from auth.users where email = 'dave@test'), false);
set role authenticated;
select test.expect_error($q$do $x$ begin for i in 1..101 loop insert into public.posts (author_id, body) values (public.me(), 'flood ' || i); end loop; end $x$$q$, 'rate_limited');
reset role;

\echo '11. experimental activity sharing is opt-in'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.expect_error($$insert into public.shared_activity (profile_id, kind, app_name, title) values (public.me(), 'media', 'Spotify', 'Song')$$, 'row-level security');
update public.profiles set share_app_activity = true where id = public.me();
insert into public.shared_activity (profile_id, kind, app_name, title, artist) values (public.me(), 'media', 'Spotify', 'Song', 'Band');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select count(*) from public.shared_activity) = 1, 'friend sees it');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok((select count(*) from public.shared_activity) = 0, 'non-friend does not (status visible to friends only)');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
update public.profiles set share_app_activity = false where id = public.me();
reset role;
select test.ok((select count(*) from public.shared_activity) = 0, 'turning it off deletes it');

\echo '12. private chats stay private'
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select test.ok((select count(*) from public.messages) = 0, 'even the owner cannot read chats that were not reported');
reset role;

\echo '13. chat features: events, mute, nickname, delete for me, voice'
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select count(*) from public.messages where chat_id = :'chat' and kind = 'system' and body = 'Bob created the group') = 1
  or (select count(*) from public.messages where chat_id = :'chat' and kind = 'system') = 0, 'group created (event only for new groups)');
select public.set_group_admin(:'chat', :'p_alice', true);
select test.ok((select count(*) from public.messages where chat_id = :'chat' and kind = 'system' and body like '% made % an admin') = 1, 'admin event line');
select public.set_group_admin(:'chat', :'p_alice', true);
select test.ok((select count(*) from public.messages where chat_id = :'chat' and kind = 'system' and body like '% made % an admin') = 1, 'no repeat when nothing changed');
select test.expect_error($$insert into public.messages (chat_id, sender_id, kind, body) values ('$$ || :'chat' || $$', public.me(), 'system', 'fake')$$, 'not_allowed');
select public.set_chat_nickname(:'chat', :'p_alice', 'Ally');
select test.ok((select nickname from public.chat_members where chat_id = :'chat' and profile_id = :'p_alice') = 'Ally', 'nickname set');
update public.chat_members set muted_until = 'infinity' where chat_id = :'chat' and profile_id = public.me();
select test.ok((select muted_until from public.my_chats() where id = :'chat') = 'infinity', 'muted');
select public.set_chat_theme(:'chat', 'ocean');
select test.ok((select theme from public.chats where id = :'chat') = 'ocean', 'theme set');
select test.ok((select count(*) from public.messages where chat_id = :'chat' and kind = 'system' and body like '% changed the theme to Ocean') = 1, 'theme event line');
select public.set_chat_theme(:'chat', 'ocean');
select test.ok((select count(*) from public.messages where chat_id = :'chat' and kind = 'system' and body like '% changed the theme to %') = 1, 'no repeat theme line');
select test.expect_error($$select public.set_chat_theme('$$ || :'chat' || $$', 'rainbow')$$, 'shop_not_yours');
select public.set_chat_emoji(:'chat', '👍');
select test.ok((select quick_emoji from public.chats where id = :'chat') = '👍', 'quick reaction set');
select public.set_chat_emoji(:'chat', '❤️');
select test.ok((select quick_emoji from public.chats where id = :'chat') is null, 'heart is the default');
select test.expect_error($$select public.set_chat_emoji('$$ || :'chat' || $$', 'http://x')$$, 'chats_quick_emoji_check');
select test.expect_error($$select public.set_chat_theme(gen_random_uuid(), 'ocean')$$, 'not_allowed');
select test.expect_error($$select public.set_chat_emoji(gen_random_uuid(), '👍')$$, 'not_allowed');
select test.expect_error($$update public.chats set theme = 'love' where id = '$$ || :'chat' || $$'$$, 'permission denied');
select test.expect_error($$update public.chat_members set role = 'admin' where profile_id = public.me()$$, 'permission denied');
select public.clear_chat(:'chat');
select test.ok(not exists (select 1 from public.my_chats() where id = :'chat'), 'deleted chat leaves my list');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.ok((select count(*) from public.messages where chat_id = :'chat') >= 3, 'alice keeps her messages');
select test.expect_error($$update public.chat_members set nickname = 'x' where profile_id = public.me()$$, 'permission denied');
insert into public.messages (chat_id, sender_id, body, audio_url, audio_ms)
  values (:'chat', public.me(), '', 'https://abc.supabase.co/storage/v1/object/public/voice/x/1.webm', 3000);
select test.expect_error($$insert into public.messages (chat_id, sender_id, body, audio_url) values ('$$ || :'chat' || $$', public.me(), '', 'https://evil.example/x.webm')$$, 'messages_audio_url_check');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select last_has_audio from public.my_chats() where id = :'chat'), 'chat is back after a new message, showing the voice clip');
select test.ok((select count(*) from public.messages m join public.chat_members c on c.chat_id = m.chat_id and c.profile_id = public.me()
  where m.chat_id = :'chat' and m.id > c.cleared_id) = 1, 'bob only sees what came after he deleted it');
reset role;

\echo '14. post privacy, restrictions, auto-follow, badges, presence'
-- alice and bob are friends; carol is a friend of bob but not of alice
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
insert into public.posts (author_id, body, audience) values (public.me(), 'only me post', 'only_me');
insert into public.posts (author_id, body, audience) values (public.me(), 'fof post', 'fof');
insert into public.posts (author_id, body, audience) values (public.me(), 'custom post', 'custom');
select public.set_post_options((select id from public.posts where body = 'custom post'), null, null, array[:'p_bob']::uuid[]);
select test.expect_error($$insert into public.posts (author_id, body, boost) values (public.me(), 'boost me', 5)$$, 'row-level security');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok(not exists (select 1 from public.posts where body = 'only me post'), 'only me is private');
select test.ok(exists (select 1 from public.posts where body = 'custom post'), 'custom: chosen friend sees it');
select test.ok(exists (select 1 from public.posts where body = 'fof post'), 'fof: friend sees it');
reset role;
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select test.ok(not exists (select 1 from public.posts where body = 'custom post'), 'staff do not see private posts that were not reported');
select test.ok(not exists (select 1 from public.posts where body = 'only me post'), 'staff do not see only-me posts');
select public.set_restrictions(:'p_carol', false, true, true, 7, 'spam');
reset role;
select test.ok(exists(select from public.notices where profile_id=:'p_carol' and title='Account restrictions' and body not like '%spam%'),'restriction notice excludes internal notes');
set role authenticated;
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.expect_error($$insert into public.posts (author_id, body) values (public.me(), 'restricted')$$, 'row-level security');
select test.ok(public.my_limits() -> 0 ->> 'posts' = 'true' and public.my_limits()::text not like '%spam%', 'carol sees her own restriction, not the note for staff');
reset role;
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select public.set_restrictions(:'p_carol', false, false, false);
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
insert into public.posts (author_id, body) values (public.me(), 'free again');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.expect_error($$select public.set_restrictions('$$ || :'p_carol' || $$', true, true, true)$$, 'not_allowed');
reset role;
select test.ok(not exists (select 1 from public.profile_badges where 'photographer' = any (badges)), 'no random photographer badge');
-- a friend request also follows
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select public.send_friend_request(:'p_carol');
reset role;
select test.ok(exists (select 1 from public.follows where follower = :'p_adam' and followee = :'p_carol'), 'friend request follows');
select test.ok((select count(*) from public.feed_posts('for_you')) >= 0, 'ranked feed runs');
delete from public.blocks where blocker=:'p_carol' and blocked=:'p_bob';
-- tags: friends of a tagged person see a friends-only post, unless they turn that off
insert into public.follows(follower,followee) values(:'p_bob',:'p_carol'),(:'p_carol',:'p_bob') on conflict(follower,followee) do update set status='accepted';
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
insert into public.posts (author_id, body, audience) values (public.me(), 'tagged friends post', 'friends');
select public.tag_people((select id from public.posts where body = 'tagged friends post'), array[:'p_bob']::uuid[]);
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok(exists (select 1 from public.posts where body = 'tagged friends post'), 'friend of a tagged person sees it');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
update public.profiles set share_tags = false, review_tags = true, status = 'invisible' where id = public.me();
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok(not exists (select 1 from public.posts where body = 'tagged friends post'), 'not after they turn sharing off');
reset role;

\echo '15. comments: only the author edits, and only the text'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
insert into public.posts (author_id, body, audience) values (public.me(), 'post for comment edits', 'public');
insert into public.comments (post_id, author_id, body)
  values ((select id from public.posts where body = 'post for comment edits'), public.me(), 'tpyo');
update public.comments set body = 'typo fixed' where body = 'tpyo';
select test.ok((select edited_at is not null from public.comments where body = 'typo fixed'), 'author can edit, edited time kept');
select test.expect_error($$update public.comments set post_id = post_id + 1 where body = 'typo fixed'$$, 'permission denied');
select test.expect_error($$update public.comments set author_id = author_id where body = 'typo fixed'$$, 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
update public.comments set body = 'bob was here' where body = 'typo fixed';
reset role;
select test.ok(exists (select 1 from public.comments where body = 'typo fixed'), 'someone else cannot edit it');
select test.ok(exists (select 1 from pg_policies where tablename = 'objects' and policyname = 'list own voice'), 'voice clips can be read back after upload');

\echo '16. group photo: only admins, only their own uploads'
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.expect_error(format($$select public.set_group_photo(%L, 'https://x.supabase.co/storage/v1/object/public/photos/' || public.me() || '/a.jpg')$$, :'chat'), 'not_group_admin');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select public.set_group_photo(:'chat', 'https://x.supabase.co/storage/v1/object/public/photos/' || public.me() || '/g.jpg');
select test.ok((select avatar_url like '%/photos/' || public.me() || '/g.jpg' from public.chats where id = :'chat'), 'admin sets the photo');
select test.ok(exists (select 1 from public.messages where chat_id = :'chat' and kind = 'system' and body like '%changed the group photo'), 'members see that it changed');
select test.expect_error(format($$select public.set_group_photo(%L, 'https://x.supabase.co/storage/v1/object/public/photos/' || %L || '/a.jpg')$$, :'chat', :'p_alice'), 'bad_photo');
select test.expect_error(format($$select public.set_group_photo(%L, 'https://evil.example/photos/x.jpg')$$, :'chat'), 'bad_photo');
select test.expect_error(format($$update public.chats set avatar_url = 'x' where id = %L$$, :'chat'), 'permission denied');
select public.set_group_photo(:'chat', null);
select test.ok((select avatar_url is null from public.chats where id = :'chat'), 'admin removes the photo');
reset role;

\echo '17. staff dashboard: right people only, no private content'
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.expect_error($$select * from public.admin_activity(7)$$, 'not_allowed');
select test.expect_error($$select * from public.admin_posts('', null, 10, 0)$$, 'not_allowed');
select test.expect_error($$select public.admin_user_detail(public.me())$$, 'not_allowed');
select test.expect_error($$select public.set_announcement('hi')$$, 'not_allowed');
select test.expect_error($$insert into public.site_announcement (body) values ('sneaky')$$, 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok((select count(*) from public.admin_activity(14)) = 14, 'moderator sees daily counts');
select test.ok(not exists (select 1 from public.admin_posts('secret', null, 50, 0)), 'friends-only posts never listed');
select test.ok(exists (select 1 from public.admin_posts('', null, 50, 0)), 'public posts listed');
select test.expect_error($$select public.admin_delete_group(gen_random_uuid())$$, 'not_allowed');
select test.expect_error($$select public.set_announcement('hi')$$, 'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select test.ok((select public.admin_user_detail(:'p_bob')->>'username') = 'bob', 'admin sees a person in full');
select test.expect_error($$select public.set_announcement('hi')$$, 'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select public.set_announcement('Porch is down for 5 minutes tonight', null, 'warning');
select test.expect_error($$select public.set_announcement('x', 'http://not-https.example')$$, 'bad_link');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select body from public.site_announcement) like 'Porch is down%', 'everyone sees the announcement');
reset role;
select test.ok(exists (select 1 from public.audit_log where action = 'announcement.set'), 'announcement is in the audit log');

\echo '18. broadcasts: admins only, one per account, everyone reads it'
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.expect_error($$select public.send_broadcast('Hi', 'Hello all')$$, 'not_allowed');
select test.expect_error($$insert into public.broadcasts (title, body) values ('x', 'y')$$, 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select test.expect_error($$select public.send_broadcast('', 'Hello')$$, 'bad_broadcast');
select test.expect_error($$select public.send_broadcast('Hi', 'Hello', 'http://x.example')$$, 'bad_link');
select test.ok(public.send_broadcast('Welcome to Porch', 'New chat features are here.', 'https://example.com') > 0, 'admin sends a broadcast');
select test.expect_error($$select public.send_broadcast('Again', 'Too soon')$$, 'broadcast_too_soon');
select test.ok((select count(*) from public.admin_broadcasts(5)) = 1, 'admin sees sent broadcasts');
reset role;
select test.ok((select count(*) from public.notifications n join public.profile_owners po on po.profile_id = n.user_id
                where n.kind = 'broadcast' group by po.owner_id order by 1 desc limit 1) = 1, 'one notification per account');
select test.ok(not exists (select 1 from public.notifications n join public.profiles p on p.id = n.user_id
                where n.kind = 'broadcast' and (p.is_bot or p.is_page)), 'no broadcast to bots or pages');
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok(exists (select 1 from public.notifications n join public.broadcasts b on b.id = n.broadcast_id
                where n.kind = 'broadcast' and b.title = 'Welcome to Porch'), 'bob gets it and can read it');
reset role;
select test.ok(exists (select 1 from public.audit_log where action = 'broadcast.sent'), 'broadcast is in the audit log');

\echo '19. private profiles and follow requests'
delete from public.friendships where (requester = :'p_adam' and addressee = :'p_carol') or (requester = :'p_carol' and addressee = :'p_adam');
delete from public.follows where follower = :'p_adam' and followee = :'p_carol';
update public.profiles set follow_privacy = 'everyone' where id = :'p_carol';
delete from public.blocks where (blocker = :'p_alice' and blocked = :'p_carol') or (blocker = :'p_carol' and blocked = :'p_alice');
delete from public.friendships where (requester = :'p_alice' and addressee = :'p_carol') or (requester = :'p_carol' and addressee = :'p_alice');
insert into public.follows(follower,followee) values(:'p_alice',:'p_carol'),(:'p_carol',:'p_alice') on conflict(follower,followee) do update set status='accepted';
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
insert into public.posts (author_id, body, audience) values (:'p_carol', 'carol private-test post', 'public') returning id as hidden_post \gset
insert into public.stories (profile_id, text_body, audience) values (:'p_carol', 'carol story', 'everyone');
update public.profiles set is_private = true where id = :'p_carol';
insert into public.posts(author_id,body,audience) values(public.me(),'private guard','public');
select test.ok((select audience='friends' from public.posts where body='private guard'),'private account cannot publish globally');
select public.record_post_views(jsonb_build_array(jsonb_build_object('id',:hidden_post,'ms',5000)));

reset role;
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select test.ok(not exists (select 1 from public.posts where body = 'carol private-test post'), 'stranger cannot see a private profile''s posts');
select public.record_post_views(jsonb_build_array(jsonb_build_object('id',:hidden_post,'ms',5000)));
select test.ok(not exists(select from public.post_views where post_id=:hidden_post),'invisible post rejected by analytics');
select test.ok((select viewers from public.post_view_counts(:hidden_post))=0,'invisible totals remain private');
select test.ok(not exists (select 1 from public.stories where text_body = 'carol story'), 'stranger cannot see its stories');
select test.ok(exists (select 1 from public.profiles where id = :'p_carol' and display_name is not null), 'stranger still sees the name and photo');
insert into public.follows (follower, followee, status) values (:'p_adam', :'p_carol', 'accepted');
select test.ok((select status from public.follows where follower = :'p_adam' and followee = :'p_carol') = 'pending', 'following a private profile is only a request');
select test.ok((public.follow_counts(:'p_carol')->>'requested')::boolean, 'requester sees "requested"');
select test.ok(not exists (select 1 from public.posts where body = 'carol private-test post'), 'a pending request still sees nothing');
select test.expect_error(format($$select public.respond_follow_request(%L, %L, true)$$, :'p_carol', :'p_adam'), 'not_allowed');
select test.expect_error(format($$update public.follows set status = 'accepted' where follower = %L$$, :'p_adam'), 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.ok(exists (select 1 from public.posts where body = 'carol private-test post'), 'friends still see everything');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok(exists (select 1 from public.notifications where user_id = :'p_carol' and kind = 'follow_request'), 'owner is told about the request');
select test.ok((select count(*) from public.follow_requests(:'p_carol')) = 1, 'owner sees the request');
select public.respond_follow_request(:'p_carol', :'p_adam', true);
reset role;
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select test.ok(exists (select 1 from public.posts where body = 'carol private-test post'), 'approved follower sees the posts');
select test.ok(exists (select 1 from public.stories where text_body = 'carol story'), 'approved follower sees the stories');
reset role;
update public.profiles set is_private = false where id = :'p_carol';

-- 20. Owner investigations (013): owner only, a reason is required, every look is logged.
select set_config('request.jwt.claim.sub', :'adam', false);
set role authenticated;
select test.expect_error(format($$select * from public.owner_investigate_chats(%L, 'checking a report about spam')$$, :'p_alice'), 'not_allowed');
select test.expect_error(format($$select * from public.owner_investigate_messages(%L, 'checking a report about spam')$$, :'chat'), 'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.expect_error(format($$select * from public.owner_investigate_messages(%L, 'checking a report about spam')$$, :'chat'), 'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select test.expect_error(format($$select * from public.owner_investigate_messages(%L, 'because')$$, :'chat'), 'reason_required');
select test.expect_error(format($$select * from public.owner_investigate_chats(%L, 'checking a report about spam')$$, :'p_alice'), 'recent_verification_required');
select set_config('request.jwt.claims','{"aal":"aal2","amr":[{"method":"totp","timestamp":100}]}',false);
select test.expect_error(format($$select * from public.owner_investigate_messages(%L, 'checking a report about spam')$$, :'chat'), 'recent_verification_required');
select set_config('request.jwt.claims',jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text,false);
select test.ok((select count(*) from public.owner_investigate_chats(:'p_alice', 'checking a report about spam')) >= 1, 'owner lists the chats');
select test.ok((select count(*) from public.owner_investigate_messages(:'chat', 'checking a report about spam')) >= 1, 'owner reads the messages');
select set_config('request.jwt.claims','{}',false);
reset role;
select test.ok((select count(*) from public.audit_log where action = 'chat.investigate_read' and details->>'reason' = 'checking a report about spam') = 1, 'the read is logged with its reason');
select test.ok((select count(*) from public.audit_log where action = 'chat.investigate_list') = 1, 'the list is logged');

\echo '21. posting as a page, quotes, friends follow each other (014)'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select public.create_page('alicebakes', 'Alice Bakes', 'Business') as alice_page \gset
-- the apps ask for the new post back; that used to fail
insert into public.posts (author_id, body) values (:'alice_page', 'fresh bread today') returning id as bread \gset
insert into public.posts (author_id, body) values (public.me(), 'returning works') returning id as mine \gset
insert into public.posts (author_id, body, quote_of) values (public.me(), 'look at this', :'bread') returning id as quoted \gset
select test.ok(:'quoted'::bigint > 0, 'a public post can be quoted');
insert into public.posts (author_id, body, audience) values (public.me(), 'alice friends only 014', 'friends');
select id as fonly from public.posts where body = 'alice friends only 014' \gset
select test.expect_error(format($$insert into public.posts (author_id, body, quote_of) values (public.me(), 'nope', %s)$$, :'fonly'), 'row-level security');
reset role;
select id as p_dave from public.profiles where username = 'dave' \gset
select id as dave from auth.users where email = 'dave@test' \gset
delete from public.follows where (follower = :'p_alice' and followee = :'p_dave') or (follower = :'p_dave' and followee = :'p_alice');
insert into public.follows(follower,followee) values (:'p_dave', :'p_alice');
select test.ok(not exists (select 1 from public.follows where follower = :'p_alice' and followee = :'p_dave'), 'a friend request alone is not a follow');
insert into public.follows(follower,followee) values (:'p_alice', :'p_dave');
select test.ok((select count(*) from public.follows where status = 'accepted' and ((follower = :'p_alice' and followee = :'p_dave') or (follower = :'p_dave' and followee = :'p_alice'))) = 2, 'new friends follow each other');
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
insert into public.posts (author_id, body) values (public.me(), 'dave post 014');
reset role;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select test.ok(exists (select 1 from public.feed_posts('following') where body = 'dave post 014'), 'a friend shows in Following');
select test.ok(exists (select 1 from public.feed_posts('friends') where body = 'dave post 014'), 'a friend shows in Friends');
delete from public.follows where follower = public.me() and followee = :'p_dave';
select test.ok(not exists (select 1 from public.feed_posts('following') where body = 'dave post 014'), 'an unfollowed friend leaves Following');
select test.ok(not exists (select 1 from public.feed_posts('friends') where body = 'dave post 014'), 'an unfollowed friend leaves Friends');
select test.ok(not public.are_friends(public.me(), :'p_dave'), 'unfollowing ends friendship');
select test.ok(exists(select from public.feed_unfollows where viewer=public.me() and author=:'p_dave'),'unfollow retained for ranked feed');
select test.ok(not exists(select from public.feed_posts('for_you') where body='dave post 014'),'unfollowed friend excluded from ranking');
reset role;

-- 22. Reacting to chat messages. The app used to send an "upsert" whose update part rewrote
-- every column, and people may only change the emoji, so every reaction was refused.
-- Now the apps update the emoji, or add a new reaction.
-- (As on a live database, where migration 006 lets people change only the emoji.)
revoke update on public.message_reactions from authenticated;
grant update (emoji) on public.message_reactions to authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select id as rmsg from public.messages where chat_id = :'chat' and kind <> 'system' order by id limit 1 \gset
select test.expect_error(format($$insert into public.message_reactions (message_id, profile_id, emoji) values (%s, public.me(), 'love')
  on conflict (message_id, profile_id) do update set message_id = excluded.message_id, profile_id = excluded.profile_id, emoji = excluded.emoji$$, :'rmsg'),
  'permission denied');
insert into public.message_reactions (message_id, profile_id, emoji) values (:'rmsg', public.me(), 'love');
reset role;
select test.ok(not exists(select from public.notifications where chat_id=:'chat' and user_id=:'p_bob' and kind='message_reaction'),'cleared or muted chat stays quiet');
set role authenticated;
update public.message_reactions set emoji = 'haha' where message_id = :'rmsg' and profile_id = public.me();
select test.ok((select emoji from public.message_reactions where message_id = :'rmsg' and profile_id = public.me()) = 'haha', 'react, then change the reaction');
select test.expect_error(format($$update public.message_reactions set profile_id = '%s' where message_id = %s$$, :'p_bob', :'rmsg'), 'permission denied');
delete from public.message_reactions where message_id = :'rmsg' and profile_id = public.me();
reset role;

-- 23. Replies under a comment, and reactions on comments (migration 015).
reset role;
update public.notification_prefs set reactions = true, comments = true where profile_id = :'p_alice';
delete from public.blocks where (blocker = :'p_alice' and blocked = :'p_dave') or (blocker = :'p_dave' and blocked = :'p_alice');
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
insert into public.posts (author_id, body) values (public.me(), 'alice post 015') returning id as p15 \gset
insert into public.comments (post_id, author_id, body) values (:'p15', public.me(), 'first comment') returning id as c1 \gset
reset role;
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
insert into public.comments (post_id, author_id, body, reply_to) values (:'p15', public.me(), 'a reply', :'c1') returning id as c2 \gset
insert into public.comments (post_id, author_id, body, reply_to) values (:'p15', public.me(), 'reply to the reply', :'c2') returning id as c3 \gset
select test.ok((select reply_to from public.comments where id = :'c3') = :'c1'::bigint, 'a reply to a reply goes under the first comment');
select test.expect_error(format($$insert into public.comments (post_id, author_id, body, reply_to) values (%s, public.me(), 'wrong post', %s)$$, :'bread', :'c1'), 'bad_reply');
insert into public.comment_reactions (comment_id, profile_id, emoji) values (:'c1', public.me(), 'love');
update public.comment_reactions set emoji = 'haha' where comment_id = :'c1' and profile_id = public.me();
select test.ok((select emoji from public.comment_reactions where comment_id = :'c1' and profile_id = public.me()) = 'haha', 'react to a comment, then change it');
select test.expect_error(format($$insert into public.comment_reactions (comment_id, profile_id, emoji) values (%s, '%s', 'love')$$, :'c1', :'p_alice'), 'row-level security');
select test.expect_error(format($$update public.comment_reactions set profile_id = '%s' where comment_id = %s$$, :'p_alice', :'c1'), 'permission denied');
reset role;
select author_id as c1_author from public.comments where id = :'c1' \gset
select test.ok(exists (select 1 from public.notifications where user_id = :'c1_author' and kind = 'comment_reaction'), 'the comment author hears about the reaction');
-- alice is the post's author and wrote the comment: she hears "replied", not also "commented" (migration 018)
select test.ok(exists (select 1 from public.notifications where user_id = :'c1_author' and kind = 'comment_reply' and post_id = :'p15'), 'the post author hears "replied to your comment"');
select test.ok(not exists (select 1 from public.notifications where user_id = :'c1_author' and kind = 'comment' and post_id = :'p15'), 'no double notice for the post author');
-- someone blocked can't see or react to the comment
insert into public.blocks (blocker, blocked) values (:'c1_author', :'p_carol') on conflict do nothing;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok(not public.can_see_comment(:'c1'), 'blocked people cannot see the comment');
select test.expect_error(format($$insert into public.comment_reactions (comment_id, profile_id, emoji) values (%s, public.me(), 'love')$$, :'c1'), 'row-level security');
reset role;
delete from public.blocks where blocker = :'c1_author' and blocked = :'p_carol';

-- 24. Choose your own reactions (migration 016): any emoji, but nothing else; reaction sets are private.
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
update public.comment_reactions set emoji = '👍' where comment_id = :'c1' and profile_id = public.me();
select test.ok((select emoji from public.comment_reactions where comment_id = :'c1' and profile_id = public.me()) = '👍', 'any emoji works as a reaction');
select test.expect_error(format($$update public.comment_reactions set emoji = '<b>hi</b>' where comment_id = %s$$, :'c1'), 'reaction_check');
select test.expect_error(format($$update public.comment_reactions set emoji = 'love you' where comment_id = %s$$, :'c1'), 'reaction_check');
insert into public.likes (post_id, user_id, kind) values (:'p15', public.me(), '🫶');
select test.ok((select kind from public.likes where post_id = :'p15' and user_id = public.me()) = '🫶', 'posts take any emoji too');
select test.ok(public.is_reaction('love') and public.is_reaction('👍🏽') and not public.is_reaction('a') and not public.is_reaction(''), 'old names and emojis pass, text does not');
insert into public.reaction_sets (profile_id, emojis) values (public.me(), array['👍','😂','🔥']);
update public.reaction_sets set emojis = array['💙','😂'] where profile_id = public.me();
select test.ok((select emojis from public.reaction_sets where profile_id = public.me()) = array['💙','😂'], 'save and change your reaction set');
select test.expect_error($$update public.reaction_sets set emojis = array['💙','💙'] where profile_id = public.me()$$, 'reaction_sets_emojis_check');
select test.expect_error($$update public.reaction_sets set emojis = array['x'] where profile_id = public.me()$$, 'reaction_sets_emojis_check');
select test.expect_error($$update public.reaction_sets set emojis = '{}' where profile_id = public.me()$$, 'reaction_sets_emojis_check');
select test.expect_error(format($$insert into public.reaction_sets (profile_id, emojis) values ('%s', array['👍'])$$, :'p_alice'), 'row-level security');
select test.expect_error(format($$update public.reaction_sets set profile_id = '%s'$$, :'p_alice'), 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok((select count(*) from public.reaction_sets) = 0, 'nobody else can see your reaction set');
reset role;

-- 25. Delivered (migration 017): mark_delivered moves only your own markers forward.
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.messages (chat_id, sender_id, body) values (:'chat', public.me(), 'delivered?') returning id as dmsg \gset
reset role;
update public.chat_members set last_delivered_id = 0 where chat_id = :'chat';
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select public.mark_delivered();
reset role;
select test.ok((select last_delivered_id from public.chat_members where chat_id = :'chat' and profile_id = :'p_alice') = :'dmsg'::bigint, 'your device marks the newest message delivered');
select test.ok((select last_delivered_id from public.chat_members where chat_id = :'chat' and profile_id = :'p_bob') = 0, 'nobody else is marked');
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select public.mark_delivered();
reset role;
select test.ok((select last_delivered_id from public.chat_members where chat_id = :'chat' and profile_id = :'p_alice') = :'dmsg'::bigint, 'running it again changes nothing');
set role anon;
select test.expect_error($$select public.mark_delivered()$$, 'permission denied');
reset role;

-- 26. Comment notifications reach the right person (migration 018).
reset role;
update public.notification_prefs set reactions = true, comments = true, mentions = true where profile_id in (:'p_bob', :'p_dave', :'p_alice');
delete from public.blocks where (blocker in (:'p_bob', :'p_dave', :'p_alice') and blocked in (:'p_bob', :'p_dave', :'p_alice'));
select coalesce(max(id), 0) as nmark from public.notifications \gset
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.comments (post_id, author_id, body) values (:'p15', public.me(), 'bob starts a thread') returning id as cb \gset
reset role;
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
insert into public.comments (post_id, author_id, body, reply_to) values (:'p15', public.me(), 'dave answers bob', :'cb') returning id as cd \gset
reset role;
select test.ok((select count(*) from public.notifications where id > :nmark and user_id = :'p_bob' and kind = 'comment_reply') = 1, 'the thread starter hears the reply');
select test.ok((select count(*) from public.notifications where id > :nmark and user_id = :'p_alice' and kind = 'comment') = 2, 'the post author still hears about each comment');
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
-- answering dave's reply: stored under bob's first comment, dave named with @
insert into public.comments (post_id, author_id, body, reply_to) values (:'p15', public.me(), '@dave thanks', :'cb');
insert into public.comments (post_id, author_id, body, reply_to) values (:'p15', public.me(), '@dave and again', :'cb');
reset role;
select test.ok((select count(*) from public.notifications where id > :nmark and user_id = :'p_dave' and kind = 'comment_reply') = 2, 'the person answered hears every reply in a back-and-forth');
select test.ok(not exists (select 1 from public.notifications where id > :nmark and user_id = :'p_dave' and kind = 'mention'), 'no second "mentioned you" for the same reply');
select test.ok(not exists (select 1 from public.notifications where id > :nmark and user_id = :'p_bob' and actor_id = :'p_bob'), 'nobody is told about their own reply');
-- reactions: told again after the earlier notice was read, not while it is unread
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
insert into public.comment_reactions (comment_id, profile_id, emoji) values (:'cb', public.me(), '👍');
delete from public.comment_reactions where comment_id = :'cb' and profile_id = public.me();
insert into public.comment_reactions (comment_id, profile_id, emoji) values (:'cb', public.me(), '😂');
reset role;
select test.ok((select count(*) from public.notifications where id > :nmark and user_id = :'p_bob' and kind = 'comment_reaction') = 1, 'one notice while it is unread');
update public.notifications set read = true where user_id = :'p_bob' and kind = 'comment_reaction';
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
delete from public.comment_reactions where comment_id = :'cb' and profile_id = public.me();
insert into public.comment_reactions (comment_id, profile_id, emoji) values (:'cb', public.me(), '🔥');
reset role;
select test.ok((select count(*) from public.notifications where id > :nmark and user_id = :'p_bob' and kind = 'comment_reaction') = 2, 'a new reaction is told again once the old notice was read');
select test.ok((select array_agg(reaction order by id) from public.notifications
  where id > :nmark and user_id = :'p_bob' and kind = 'comment_reaction') = array['👍', '🔥'],
  'comment reaction notices record the emoji that generated each notice');
set role authenticated;
select test.expect_error($$select public.comment_reply_targets(1, '', null, 1)$$, 'permission denied');
reset role;

-- 020: friends / followers / following lists and who may see them
reset role;
delete from public.blocks where blocker in (:'p_bob', :'p_carol', :'p_dave') and blocked in (:'p_bob', :'p_carol', :'p_dave');
update public.profiles set is_private = false, friends_list_visibility = 'everyone', follows_list_visibility = 'everyone'
 where id in (:'p_bob', :'p_carol', :'p_dave');
delete from public.friendships where (requester = :'p_bob' and addressee = :'p_carol') or (requester = :'p_carol' and addressee = :'p_bob');
insert into public.follows(follower,followee) values(:'p_bob',:'p_carol'),(:'p_carol',:'p_bob') on conflict(follower,followee) do update set status='accepted';
insert into public.follows (follower, followee) values (:'p_bob', :'p_carol') on conflict (follower, followee) do nothing;
update public.follows set status = 'accepted' where follower = :'p_bob' and followee = :'p_carol';
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok((select count(*) from public.follows where follower = :'p_bob' and followee = :'p_carol') = 1, 'lists open by default');
select test.ok(exists (select 1 from public.profile_friends(:'p_carol') where id = :'p_bob'), 'friends list open by default');
reset role;
update public.profiles set follows_list_visibility = 'only_me' where id = :'p_bob';
update public.profiles set friends_list_visibility = 'only_me' where id = :'p_carol';
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok((select count(*) from public.follows where follower = :'p_bob' and followee = :'p_carol') = 0, 'hidden following list hides the follow on both lists');
select test.ok(not exists (select 1 from public.profile_friends(:'p_carol')), 'hidden friends list');
select test.ok(not exists (select 1 from public.profile_friends(:'p_bob') where id = :'p_carol'), 'a friend who hides their list is left off others');
select test.ok((select (public.follow_counts(:'p_carol')->>'followers')::int) >= 1, 'counts still shown');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select count(*) from public.follows where follower = :'p_bob' and followee = :'p_carol') = 1, 'you always see your own follows');
select test.ok(exists (select 1 from public.profile_friends(:'p_bob') where id = :'p_carol'), 'your own friends list shows everyone');
update public.profiles set friends_list_visibility = 'friends' where id = public.me();
select test.ok((select friends_list_visibility from public.profiles where id = public.me()) = 'friends', 'setting saved');
select test.expect_error($$update public.profiles set follows_list_visibility = 'nobody' where id = public.me()$$, 'follows_list_visibility_check');
update public.profiles set friends_list_visibility = 'only_me' where id = :'p_carol';
reset role;
select test.ok((select friends_list_visibility from public.profiles where id = :'p_carol') = 'only_me', 'cannot change someone else''s setting');
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok(exists (select 1 from public.profile_friends(:'p_bob') where id = :'p_carol'), 'friends-only list: friends see it');
select test.ok((select count(*) from public.follows where follower = :'p_bob' and followee = :'p_carol') = 1, 'you see who follows you');
reset role;
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok(not exists (select 1 from public.profile_friends(:'p_bob')), 'friends-only list: others do not');
select test.ok(not exists (select 1 from public.friendships where requester = :'p_bob' and addressee = :'p_carol'), 'friendships themselves stay private');
reset role;
update public.profiles set friends_list_visibility = 'everyone', follows_list_visibility = 'everyone' where id in (:'p_bob', :'p_carol');

-- 021: default audience and special badges
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select default_audience from public.profiles where id = public.me()) = 'public', 'default audience starts public');
update public.profiles set default_audience = 'friends' where id = public.me();
select test.ok((select default_audience from public.profiles where id = public.me()) = 'friends', 'default audience saved');
select test.expect_error($$update public.profiles set default_audience = 'custom' where id = public.me()$$, 'default_audience_check');
select test.ok((select count(*) from public.badges where key in ('porch_staff', 'early_supporter', 'bug_hunter', 'creator', 'legend') and not automatic) = 5, 'special badges exist');
select test.expect_error($$select public.give_badge('$$ || :'p_bob' || $$', 'legend', true)$$, 'not_allowed');
reset role;

-- 022: post edits, "Show last", notices from Porch
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.posts (author_id, body) values (public.me(), 'Bob typo pots');
update public.posts set body = 'Bob typo posts' where body = 'Bob typo pots';
select test.ok((select edited_at is not null from public.posts where body = 'Bob typo posts'), 'author edits a post, marked edited');
select test.expect_error($$update public.posts set boost = 5 where body = 'Bob typo posts'$$, 'permission denied');
select test.expect_error($$update public.posts set audience = 'only_me' where body = 'Bob typo posts'$$, 'permission denied');
select test.ok((select edited_at from public.feed_posts('following', null, 50) where body = 'Bob typo posts') is not null, 'feed returns edited_at');
reset role;
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
update public.posts set body = 'hacked' where body = 'Bob typo posts';
reset role;
select test.ok(exists (select 1 from public.posts where body = 'Bob typo posts'), 'others cannot edit a post');
-- "Show last": a demoted fresh post comes after an old normal one
update public.posts set boost = 0.1 where body = 'Bob typo posts';
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select test.ok((select score from public.feed_posts('for_you', null, 50) where body = 'Bob typo posts') < -1000,
               'show last sorts under everything');
-- notices
select public.mod_remove_post((select id from public.posts where body = 'Bob typo posts'), 'spam links');
select test.ok((select count(*) from public.notices where profile_id <> public.me()) = 0, 'staff cannot read other people''s notices');
select test.ok(public.send_notice(:'p_bob', 'Hello', 'Please read the rules.') is not null, 'moderator sends a notice');
select test.expect_error($$select public.send_notice('$$ || :'p_bob' || $$', '', 'x')$$, 'bad_notice');
select test.expect_error($$select public.give_notice('$$ || :'p_bob' || $$', 'message', 'x', 'y')$$, 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select count(*) from public.notices where kind = 'post_removed' and body like '%spam links%' and body like '%Bob typo posts%') = 1,
               'author told why the post was removed');
select test.ok((select count(*) from public.notifications n join public.notices x on x.id = n.notice_id where n.kind = 'notice') >= 2, 'notices are in notifications');
select test.expect_error($$select sent_by from public.notices$$, 'permission denied');
select test.expect_error($$select public.send_notice('$$ || :'p_carol' || $$', 'x', 'y')$$, 'not_allowed');
select test.expect_error($$insert into public.notices (profile_id, title, body) values (public.me(), 'x', 'y')$$, 'permission denied');
reset role;
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok((select count(*) from public.notices) = 0, 'others cannot read your notices');
reset role;

-- 023: one early badge
select test.ok(not exists (select 1 from public.badges where key = 'early_member'), 'early member badge removed');
select test.ok(not exists (select 1 from public.profile_badges where 'early_member' = any(badges)), 'nobody shows early member');
select test.ok(exists (select 1 from public.profile_badges where 'early_supporter' = any(badges)), 'first people get early supporter');
select test.ok(not exists (select 1 from public.profile_badges b
                            where (select count(*) from unnest(b.badges) x where x = 'early_supporter') > 1), 'shown once');

-- 025: stories row, staff removal, story replies
reset role;
delete from public.follows where follower = :'p_dave' and followee = :'p_bob';
delete from public.blocks where (blocker = :'p_dave' and blocked = :'p_bob') or (blocker = :'p_bob' and blocked = :'p_dave');
update public.profiles set is_private = false where id in (:'p_bob', :'p_dave');
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
insert into public.stories (profile_id, text_body, audience) values (public.me(), 'Bob public story', 'everyone');
select test.ok(exists (select 1 from public.story_tray() where text_body = 'Bob public story'), 'your own story is in your row');
reset role;
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok(exists (select 1 from public.stories where text_body = 'Bob public story'), 'public story can be opened');
select test.ok(not exists (select 1 from public.story_tray() where text_body = 'Bob public story'), 'not in the row when not following');
insert into public.follows (follower, followee) values (public.me(), :'p_bob');
select test.ok(exists (select 1 from public.story_tray() where text_body = 'Bob public story'), 'in the row when following');
select public.start_direct_chat(:'p_bob') as dave_bob_chat \gset
insert into public.messages (chat_id, sender_id, body, story_id, story_ref)
  values (:'dave_bob_chat', public.me(), 'nice!', (select id from public.stories where text_body = 'Bob public story'),
          '{"image_url": "https://evil.example/x.png"}');
select test.ok((select story_ref->>'text' = 'Bob public story' and story_ref->>'image_url' is null
                  from public.messages where body = 'nice!' and chat_id = :'dave_bob_chat'), 'story copy made by the database, not the app');
select test.expect_error($$select public.mod_remove_story(1, 'x')$$, 'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'carol', false);
set role authenticated;
select public.mod_remove_story((select id from public.stories where text_body = 'Bob public story'), 'not allowed here');
reset role;
select test.ok(not exists (select 1 from public.stories where text_body = 'Bob public story'), 'staff removed the story');
select test.ok(exists (select 1 from public.notices where profile_id = :'p_bob' and kind = 'story_removed' and body like '%not allowed here%'), 'owner told why');
select test.ok((select story_ref->>'text' from public.messages where body = 'nice!' and chat_id = :'dave_bob_chat') = 'Bob public story', 'reply keeps its story card');

-- 026: people suggestions
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok(not exists (select 1 from public.people_suggestions(50) s where s.id = public.me()), 'never suggests yourself');
select test.ok(not exists (select 1 from public.people_suggestions(50) s join public.follows f on f.followee = s.id and f.follower = public.me()), 'never suggests people you follow');
select test.ok(not exists (select 1 from public.people_suggestions(50) s join public.profiles p on p.id = s.id where p.is_bot or p.is_page), 'no bots or pages');
select test.ok((select count(*) from public.people_suggestions(50)) > 0, 'there are suggestions');
insert into public.suggestion_hides (profile_id, hidden) values (public.me(), (select id from public.people_suggestions(1)));
select test.ok(not exists (select 1 from public.people_suggestions(50) s join public.suggestion_hides h on h.hidden = s.id and h.profile_id = public.me()), 'removed suggestions stay away');
select test.expect_error($$insert into public.suggestion_hides (profile_id, hidden) values ('$$ || :'p_bob' || $$', '$$ || :'p_carol' || $$')$$, 'row-level security');
reset role;

-- 027: For you ranking, post views
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.ok((select count(*) from public.feed_posts('for_you', null, 50)) >= 0, 'for you runs');
select public.record_post_views(jsonb_build_array(jsonb_build_object('id', (select id from public.posts where author_id <> public.me() order by id limit 1), 'ms', 999999),
                                                  jsonb_build_object('id', 'x; drop table posts'), 'junk'), 30);
select test.ok((select count(*) from public.post_views) = 1, 'a view is recorded, junk ignored');
select test.ok((select dwell_ms from public.post_views) = 60000, 'time on a post is capped');
select test.ok((select seconds from public.usage_days) = 30, 'feed time is recorded');
select public.record_post_views(jsonb_build_array(jsonb_build_object('id', (select id from public.posts where author_id = public.me() limit 1), 'ms', 10)));
select test.ok((select count(*) from public.post_views) = 1, 'your own posts are not counted');
select test.expect_error($$insert into public.post_views (profile_id, post_id) values (public.me(), 1)$$, 'permission denied');
select test.expect_error($$select * from public.admin_usage(7)$$, 'not_allowed');
select test.ok((select viewers from public.post_view_counts((select post_id from public.post_views limit 1))) = 1, 'view totals per post');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok((select count(*) from public.post_views) = 0, 'people cannot see others'' views');
reset role;


-- The first story reply from a nonfriend is a request too.
select set_config('request.jwt.claim.sub', :'dave', false);
set role authenticated;
select test.expect_error(format('insert into public.messages(chat_id,sender_id,body) values (%L,public.me(),%L)', :'dave_bob_chat','again'),'request_pending');
select test.expect_error(format('select public.answer_chat_request(%L,true)',  :'dave_bob_chat'),'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.ok(exists(select from public.my_chats() where id=:'dave_bob_chat' and request_state='pending'),'request appears separately');
select public.answer_chat_request(:'dave_bob_chat',true);
insert into public.message_reactions(message_id,profile_id,emoji) values((select id from public.messages where chat_id=:'dave_bob_chat' and body='nice!' limit 1),public.me(),'love');
reset role;
select test.ok(exists(select from public.notifications where chat_id=:'dave_bob_chat' and user_id=:'p_dave' and kind='message_reaction'),'reaction notifies sender in an accepted chat');
select test.ok(exists(select from public.notifications where chat_id = :'dave_bob_chat' and user_id = :'p_dave'
  and kind = 'message_reaction' and reaction = 'love'), 'message reaction notice includes the emoji');
set role authenticated;
insert into public.messages(chat_id,sender_id,body) values(:'dave_bob_chat',public.me(),'accepted');
insert into public.messages(chat_id,sender_id,body,client_id) values(:'dave_bob_chat',public.me(),'once','11111111-1111-4111-8111-111111111111');
select test.expect_error(format('insert into public.messages(chat_id,sender_id,body,client_id) values (%L,public.me(),%L,%L)', :'dave_bob_chat','once','11111111-1111-4111-8111-111111111111'),'duplicate key');
update public.profiles set message_privacy='nobody' where id=public.me();
select test.ok(not public.can_reach(:'p_alice',public.me()),'nobody setting blocks requests');
reset role;

-- Owner assistance must be authorized for each account and never changes its password.
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.expect_error(format('select public.staff_password_reset_target(%L,%L)', :'p_alice','verified in person'),'not_allowed');
reset role;
select set_config('request.jwt.claim.sub', :'owner', false);
set role authenticated;
select test.expect_error(format('select public.staff_password_reset_target(%L,%L)', :'p_alice','verified in person'),'recent_verification_required');
select set_config('request.jwt.claims',jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text,false);
select test.expect_error(format('select public.staff_password_reset_target(%L,%L)', :'p_owner','verified in person'),'not_allowed');
select test.expect_error(format('select public.staff_password_reset_target(%L,%L)', :'p_alice','short'),'reason_required');
select test.ok(public.staff_password_reset_target(:'p_alice','verified in person')=:'alice','owner can authorize recovery');
select test.expect_error(format('select public.staff_password_reset_target(%L,%L)', :'p_alice','verified in person'),'too_frequent');
reset role;
select test.ok((select count(*) from public.audit_log where action='account.recovery_requested' and target_owner=:'alice')=1,'only authorized attempt logged');
select test.ok(exists(select from public.notices where profile_id=:'p_alice' and title='Password help requested'),'account warned');
select set_config('request.jwt.claims','{}',false);

\echo 'bot avatar storage belongs to the bot, not a personal profile'
select test.ok(exists (
  select from storage.buckets
    where id = 'bot-avatars' and public and file_size_limit = 1048576
      and allowed_mime_types = array['image/jpeg']
), 'bot avatars use the separate bounded public bucket');

select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select public.create_bot('avatar_test_bot', 'Avatar test bot')->>'profile_id' as avatar_bot \gset
select :'avatar_bot' || '/11111111-1111-4111-8111-111111111111.jpg' as avatar_path \gset
insert into storage.objects(bucket_id, name) values ('bot-avatars', :'avatar_path');
select test.ok(exists(select from storage.objects where bucket_id = 'bot-avatars' and name = :'avatar_path'), 'bot owner may write their avatar');
select test.expect_error(format('insert into storage.objects(bucket_id,name) values (%L,%L)', 'bot-avatars', :'p_alice' || '/11111111-1111-4111-8111-111111111111.jpg'), 'row-level security');
select test.expect_error(format('insert into storage.objects(bucket_id,name) values (%L,%L)', 'bot-avatars', :'avatar_bot' || '/nested/11111111-1111-4111-8111-111111111111.jpg'), 'row-level security');
select test.expect_error(format('insert into storage.objects(bucket_id,name) values (%L,%L)', 'bot-avatars', :'avatar_bot' || '/11111111-1111-4111-8111-111111111111.svg'), 'row-level security');
reset role;

select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.expect_error(format('insert into storage.objects(bucket_id,name) values (%L,%L)', 'bot-avatars', :'avatar_bot' || '/22222222-2222-4222-8222-222222222222.jpg'), 'row-level security');
select test.ok(not exists(select from storage.objects where bucket_id = 'bot-avatars' and name = :'avatar_path'), 'unrelated account cannot list bot objects');
delete from storage.objects where bucket_id = 'bot-avatars' and name = :'avatar_path';
reset role;
select test.ok(exists(select from storage.objects where bucket_id = 'bot-avatars' and name = :'avatar_path'), 'unrelated account cannot delete the avatar');

select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
delete from storage.objects where bucket_id = 'bot-avatars' and name = :'avatar_path';
reset role;
select test.ok(not exists(select from storage.objects where bucket_id = 'bot-avatars' and name = :'avatar_path'), 'bot owner may delete the avatar');

\echo 'bot image URLs can actually be saved after uploading'
select set_config('request.jwt.claim.sub', :'alice', false);
set role authenticated;
select 'https://abc.supabase.co/storage/v1/object/public/bot-avatars/' || :'avatar_path' as bot_avatar_url \gset
select 'https://abc.supabase.co/storage/v1/object/public/bot-avatars/' || :'avatar_bot' || '/22222222-2222-4222-8222-222222222222.jpg' as bot_cover_url \gset
select public.save_bot_profile_media(:'avatar_bot', 'Image test bot', 'With images', :'bot_avatar_url', :'bot_cover_url');
select test.ok(exists(select from public.profiles where id = :'avatar_bot' and avatar_url = :'bot_avatar_url' and cover_url = :'bot_cover_url'), 'bot avatar and cover URLs save');
select public.save_bot_profile_media(:'avatar_bot', 'Image test bot', 'Bio only', null, null);
select test.ok(exists(select from public.profiles where id = :'avatar_bot' and avatar_url = :'bot_avatar_url' and cover_url = :'bot_cover_url'), 'bio edit preserves both images');
select test.expect_error(format('select public.save_bot_profile_media(%L,%L,%L,%L,null)', :'avatar_bot', 'Image test bot', 'bad avatar', replace(:'bot_avatar_url', :'avatar_bot', :'p_bob')), 'profiles_avatar_url_check');
select test.expect_error(format('select public.save_bot_profile_media(%L,%L,%L,null,%L)', :'avatar_bot', 'Image test bot', 'bad cover', 'https://example.org/photo.jpg'), 'profiles_cover_url_check');
select test.expect_error(format('update public.profiles set avatar_url=%L where id=%L', :'bot_avatar_url', :'p_alice'), 'profiles_avatar_url_check');
reset role;
select set_config('request.jwt.claim.sub', :'bob', false);
set role authenticated;
select test.expect_error(format('select public.save_bot_profile_media(%L,%L,%L,null,null)', :'avatar_bot', 'Other bot', 'unauthorized'), 'not your bot');
reset role;
\echo 'core tests passed'
