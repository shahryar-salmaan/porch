-- Songs on notes, posts and stories (212).
\set ON_ERROR_STOP on
begin;
insert into auth.users (id, email, raw_user_meta_data) values ('00000000-0000-0000-0212-000000000001', 'song1@example.com', '{"username":"song_ann","display_name":"Ann","birth_date":"1999-01-01"}');
create function pg_temp.act(u text) returns void language plpgsql as $$ begin perform set_config('request.jwt.claims', json_build_object('sub', u, 'role', 'authenticated')::text, true); perform set_config('request.jwt.claim.sub', u, true); end $$;
create function pg_temp.fails(q text, want text) returns void language plpgsql as $$
begin
  begin execute q; exception when others then
    if sqlerrm not like '%' || want || '%' then raise exception 'wanted %, got % for %', want, sqlerrm, q; end if; return; end;
  raise exception 'should have failed: %', q;
end $$;
create function pg_temp.song(extra jsonb default '{}') returns jsonb language sql as $$
  select '{"id":"123","title":"Evening Ferry","artist":"The Made Ups","cover":"https://is1-ssl.mzstatic.com/image/thumb/a/100x100bb.jpg","clip":"https://audio-ssl.itunes.apple.com/itunes-assets/a.m4a","link":"https://music.apple.com/us/album/a/1?i=123","x":"<b>"}'::jsonb || extra $$;
select pg_temp.act('00000000-0000-0000-0212-000000000001');
set local role authenticated;
do $$
declare v_me uuid := public.me(); v_id bigint; j jsonb;
begin
  -- a note with only a song gets words for older apps, and nothing extra is kept
  insert into public.notes (profile_id, body, audience, song) values (v_me, '', 'friends', pg_temp.song());
  select song into j from public.notes where profile_id = v_me;
  assert not j ? 'x' and j->>'title' = 'Evening Ferry', j::text;
  assert (select body from public.notes where profile_id = v_me) = '🎵 Evening Ferry · The Made Ups';
  -- another song, and none
  insert into public.notes (profile_id, body, song) values (v_me, 'hi', pg_temp.song('{"id":"9"}')) on conflict (profile_id) do update set body = excluded.body, song = excluded.song;
  assert (select song->>'id' from public.notes where profile_id = v_me) = '9';
  update public.notes set song = null, body = 'quiet' where profile_id = v_me;
  assert (select song from public.notes where profile_id = v_me) is null;

  insert into public.posts (author_id, body, audience, song) values (v_me, '', 'public', pg_temp.song()) returning id into v_id;
  assert (select body from public.posts where id = v_id) = '🎵 Evening Ferry · The Made Ups';
  select public.feed_posts_with_photos(p_post => v_id)->0 into j;
  assert j->'song'->>'artist' = 'The Made Ups', j::text;
  insert into public.posts (author_id, body, audience) values (v_me, 'no song', 'public') returning id into v_id;
  assert public.feed_posts_with_photos(p_post => v_id)->0->'song' = 'null'::jsonb;

  insert into public.stories (profile_id, text_body, song) values (v_me, 'evening', pg_temp.song()) returning id into v_id;
  assert (select song->>'id' from public.stories where id = v_id) = '123';
end $$;
select pg_temp.fails(format('insert into public.posts (author_id, body, song) values (%L, ''a'', %L)', public.me(), pg_temp.song(x::jsonb)), 'song_bad')
  from unnest(array['{"clip":"https://evil.example/a.mp3"}', '{"clip":"http://audio-ssl.itunes.apple.com/a"}', '{"cover":"https://mzstatic.com.evil.example/a"}', '{"link":"javascript:alert(1)"}', '{"id":"1; drop"}', '{"title":" "}', '{"artist":null}']) x;
select pg_temp.fails(format('insert into public.posts (author_id, body, song) values (%L, ''a'', ''[]'')', public.me()), 'song_bad');
-- without a song nothing is different: an empty post is still refused
select pg_temp.fails(format('insert into public.posts (author_id, body) values (%L, '''')', public.me()), 'posts_has_content');
reset role;
insert into porch_private.rules (key, value) values ('music.on', 0) on conflict (key) do update set value = 0;
set local role authenticated;
select pg_temp.fails(format('insert into public.posts (author_id, body, song) values (%L, ''a'', %L)', public.me(), pg_temp.song()), 'music_off');
do $$ begin
  assert (select public.feed_posts_with_photos(p_post => (select max(id) from public.posts where song is not null and author_id = public.me()))->0->'song') = 'null'::jsonb, 'hidden when switched off';
end $$;
rollback;
\echo 'songs: ok'
