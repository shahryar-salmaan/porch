-- Database update 212: a song on a note, a post or a story (the owner's wish, 2 Jan 2027).
--
-- Only which song it is stands here: its number at Apple, title, artist, and Apple's addresses for the cover, the
-- 30-second preview and its page. The sound itself is never saved here: people's devices play it straight from Apple.
--   * never together with a video (Apple's rules: a preview may not be put under a film)
--   * a song alone gets words ("🎵 Title · Artist"), so older apps show something; the apps hide them (songOnly)
--   * the rule `music.on` = 0 ends it: no new ones, and none shown in the feeds. Notes and stories are gone after a day.
-- Safe to run again.
begin;

alter table public.notes   add column if not exists song jsonb;
alter table public.posts   add column if not exists song jsonb;
alter table public.stories add column if not exists song jsonb;
grant select (song), insert (song) on public.posts to authenticated;

do $$
declare d text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if position('music.on' in d) = 0 then
    if position('    (''bots.on''' in d) = 0 then raise exception 'migration 212: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', $r$    ('music.on',                  'Posts',    'Songs',                         '1 = people can put a song on a note, post or story. 0 = no new songs, and songs on posts are hidden.', 1, 0, 1),
    ('bots.on'$r$);
  end if;
end $$;

/** The words a song alone gets. The apps say the same (songWords) and hide them. */
create or replace function public.song_words(p_song jsonb, p_most integer) returns text
language sql immutable set search_path = '' as $$
  select left('🎵 ' || (p_song->>'title') || ' · ' || (p_song->>'artist'), p_most)
$$;
revoke all on function public.song_words(jsonb, integer) from public, anon;
grant execute on function public.song_words(jsonb, integer) to authenticated;

/** Lets only a real song of Apple's through, with nothing else in it. */
create or replace function public.song_guard() returns trigger
language plpgsql security definer set search_path = '' as $$
declare v jsonb := new.song;
begin
  if tg_op = 'UPDATE' and v is not distinct from old.song then return new; end if;
  if v is null then return new; end if;
  if tg_op = 'UPDATE' and tg_table_name <> 'notes' then new.song := old.song; return new; end if;   -- chosen once
  if public.rule('music.on') = 0 then raise exception 'music_off'; end if;
  if jsonb_typeof(v) <> 'object' or coalesce(v->>'id', '') !~ '^[0-9]{1,15}$'
     or coalesce(btrim(v->>'title'), '') = '' or coalesce(btrim(v->>'artist'), '') = ''
     or coalesce(v->>'clip', '')  !~ '^https://[a-z0-9-]+\.itunes\.apple\.com/[^\s"<>]+$'
     or coalesce(v->>'cover', '') !~ '^https://[a-z0-9-]+\.mzstatic\.com/[^\s"<>]+$'
     or coalesce(v->>'link', '')  !~ '^https://(music|itunes|geo\.music)\.apple\.com/[^\s"<>]+$'
     or length(v::text) > 2000
     or to_jsonb(new)->'video' is not null and to_jsonb(new)->'video' <> 'null'::jsonb
    then raise exception 'song_bad'; end if;
  new.song := jsonb_build_object('id', v->>'id', 'title', left(btrim(v->>'title'), 100), 'artist', left(btrim(v->>'artist'), 100),
    'cover', v->>'cover', 'clip', v->>'clip', 'link', v->>'link');
  if tg_table_name = 'notes' then
    if btrim(coalesce(new.body, '')) = '' then new.body := public.song_words(new.song, 60); end if;
  elsif tg_table_name = 'posts' then
    if btrim(coalesce(new.body, '')) = '' and new.image_url is null and new.quote_of is null then new.body := public.song_words(new.song, 220); end if;
  end if;
  return new;
end $$;
revoke all on function public.song_guard() from public, anon, authenticated;

drop trigger if exists notes_song_guard on public.notes;
create trigger notes_song_guard before insert or update on public.notes for each row execute function public.song_guard();
drop trigger if exists posts_song_guard on public.posts;
create trigger posts_song_guard before insert or update on public.posts for each row execute function public.song_guard();
drop trigger if exists stories_song_guard on public.stories;
create trigger stories_song_guard before insert or update on public.stories for each row execute function public.song_guard();

-- the feeds, groups, profiles and an opened post bring the song along
do $$
declare d text; f regprocedure := 'public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer)'::regprocedure;
begin
  d := replace(pg_get_functiondef(f), chr(13), '');
  if position('p.song' in d) = 0 then
    if position('''video'', p.video,' in d) = 0 then raise exception 'migration 212: feed_posts_with_photos looks different'; end if;
    execute replace(d, '''video'', p.video,', '''video'', p.video, ''song'', case when p.song is not null and public.rule(''music.on'') > 0 then p.song end,');
  end if;
end $$;

notify pgrst, 'reload schema';
commit;
