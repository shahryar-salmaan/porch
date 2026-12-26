-- 144: stories really end after 24 hours (the owner's wish): the story, its video and its picture are deleted.
-- Only what someone keeps in a highlight stays, without its video. And stories can be videos now (139 has posts' and chats').
-- A video for a story is told by its name (<profile>/story-....mp4), so the helper at Cloudflare needs no change.
-- Pictures: names to delete go in `files_to_delete`; the push function deletes them at Supabase (it alone may),
-- and the helper's hourly round then drops its copy. Safe to run again.
begin;
alter table public.videos drop constraint if exists videos_place_check;
alter table public.videos add constraint videos_place_check check (place in ('posts', 'chats', 'stories'));
alter table public.stories add column if not exists video jsonb;

create or replace function porch_private.rule_catalog()
returns table (key text, grp text, label text, help text, def integer, min_value integer, max_value integer)
language sql immutable set search_path = '' as $$
  values
    ('signup.open',                 'Sign-up',      'New sign-ups open',                 '1 = open, 0 = paused (for example during a spam attack). People who already have an account can still sign in.', 1, 0, 1),
    ('signup.per_hour',             'Sign-up',      'New accounts per network, per hour', 'Many phones in Bangladesh share one network address, so keep this above 1.', 3, 1, 100),
    ('signup.per_day',              'Sign-up',      'New accounts per network, per day',  '', 10, 1, 500),
    ('new.age_hours',               'New accounts', 'An account counts as new for (hours)', 'New accounts get the limits below. 0 turns this off.', 24, 0, 720),
    ('new.posts_per_hour',          'New accounts', 'Posts per hour (new accounts)',      '0 = no limit.', 20, 0, 1000),
    ('new.comments_per_hour',       'New accounts', 'Comments per hour (new accounts)',   '0 = no limit.', 200, 0, 5000),
    ('new.friend_requests_per_hour','New accounts', 'Friend requests per hour (new accounts)', 'Spam accounts often send many friend requests first. 0 = no limit.', 40, 0, 1000),
    ('new.messages_per_minute',     'New accounts', 'Messages per minute (new accounts)', '0 = no limit.', 60, 0, 1000),
    ('posts.per_hour',              'Everyone',     'Posts per hour',                    'Only stops scripts; 0 = no limit.', 100, 0, 1000),
    ('comments.per_hour',           'Everyone',     'Comments per hour',                 'Only stops scripts; 0 = no limit.', 1000, 0, 5000),
    ('messages.per_minute',         'Everyone',     'Messages per minute',               'Two a second: only stops scripts; 0 = no limit.', 120, 0, 1000),
    ('friend_requests.per_hour',    'Everyone',     'Friend requests per hour',          'Only stops scripts; 0 = no limit.', 200, 0, 1000),
    ('follows.per_hour',            'Everyone',     'Follows per hour',                  'Only stops scripts; 0 = no limit.', 500, 0, 5000),
    ('reports.per_hour',            'Everyone',     'Reports per hour',                  'Only stops scripts; 0 = no limit.', 100, 0, 1000),
    -- 139: videos live only at Cloudflare, and each one is deleted by itself on its last day
    ('videos.on',                   'Videos',       'Sharing videos',                    'Turn off to stop new videos. Those already shared stay until their last day.', 1, 0, 1),
    ('videos.posts_per_day',        'Videos',       'Videos on posts, a day each',       '', 3, 1, 50),
    ('videos.chats_per_day',        'Videos',       'Videos in chats, a day each',       '', 10, 1, 100),
    ('videos.stories_per_day',      'Videos',       'Videos in stories, a day each',     'They are deleted with the story, after 24 hours.', 5, 0, 50),
    ('videos.post_days',            'Videos',       'A post''s video stays (days)',      'Counts for videos shared from now on.', 90, 1, 365),
    ('videos.chat_days',            'Videos',       'A chat''s video stays (days)',      'Counts for videos shared from now on.', 30, 1, 365),
    ('videos.room_gb',              'Videos',       'Room for all videos (GB)',          'New ones wait when it is full, so photos always have room. All files together have 9 GB.', 6, 1, 8),
    ('games.coin_max',              'Games',        'Coins in a Coin match, each player', 'The most each player can put in. 0 turns Coin matches off.', 50, 0, 500),
    ('games.coin_per_day',          'Games',        'Coin matches a day, each person', '', 5, 1, 50)
$$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

create or replace function public.file_add(p_bucket text, p_name text, p_bytes bigint, p_type text)
returns text language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare b storage.buckets; v_folder uuid; v_ok boolean; v_video boolean := false; v_place text;
begin
  if auth.uid() is null or public.is_banned() or p_bytes is null or p_bytes < 1
     or p_name !~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}(/[A-Za-z0-9_-][A-Za-z0-9_.-]{0,119}){1,3}$' then return 'no'; end if;
  v_folder := split_part(p_name, '/', 1)::uuid;
  v_ok := case p_bucket
    when 'photos' then public.owns_folder(p_name)
    when 'videos' then public.owns_folder(p_name) and v_folder = public.me() and split_part(p_name, '/', 3) = ''
    when 'bot-avatars' then public.can_manage_bot_avatar(p_name)
    when 'chat-media' then v_folder = public.me() and exists (
      select from public.chat_members cm where cm.profile_id = v_folder and cm.chat_id::text = split_part(p_name, '/', 2))
    else false end;
  if v_ok is not true then return 'no'; end if;
  v_video := p_bucket = 'videos' or (p_bucket = 'chat-media' and p_name like '%.mp4');
  if v_video then
    if p_type is distinct from 'video/mp4' or p_name not like '%.mp4' then return 'type'; end if;
    if p_bytes > 10 * 1048576 then return 'big'; end if;
    v_place := case when p_bucket <> 'videos' then 'chats' when split_part(p_name, '/', 2) like 'story-%' then 'stories' else 'posts' end;
  else
    select * into b from storage.buckets where id = p_bucket;
    if not found or not (coalesce(p_type, '') = any (b.allowed_mime_types)) then return 'type'; end if;
    if p_bytes > b.file_size_limit then return 'big'; end if;
  end if;
  -- one at a time for each person, so many at once can't slip past the limit
  perform pg_advisory_xact_lock(hashtextextended('file_add:' || case when v_video then auth.uid() else v_folder end, 0));
  if v_video then
    if public.rule('videos.on') = 0 then return 'video_off'; end if;
    if public.videos_today(v_place) >= public.rule('videos.' || v_place || '_per_day') then return 'video_limit'; end if;
    if (select coalesce(sum(bytes), 0) + p_bytes from public.videos where gone_at is null) > public.rule('videos.room_gb') * 1073741824::bigint then return 'video_room'; end if;
  end if;
  if (select coalesce(sum(f.bytes), 0) + p_bytes from public.stored_files f
       where f.profile_id = v_folder and f.created_at > now() - interval '1 day') > 300 * 1048576::bigint then return 'limit'; end if;
  if (select coalesce(sum(f.bytes), 0) + p_bytes from public.stored_files f) > 9 * 1073741824::bigint then return 'full'; end if;
  if v_video then
    insert into public.videos (name, place, profile_id, bytes) values (p_name, v_place, v_folder, p_bytes) on conflict do nothing;
    if not found then return 'no'; end if;   -- a name is used once
  end if;
  insert into public.stored_files (bucket, name, profile_id, bytes) values (p_bucket, p_name, v_folder, p_bytes)
  on conflict (bucket, name) do nothing;
  return 'ok';
end $$;

-- What the apps show before you pick one: how many are left today, and how long it stays.
create or replace function public.my_video_room()
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  select jsonb_build_object('allowed', public.rule('videos.on') = 1 and (select coalesce(sum(bytes), 0) from public.videos where gone_at is null) < public.rule('videos.room_gb') * 1073741824::bigint,
    'post_days', public.rule('videos.post_days'), 'chat_days', public.rule('videos.chat_days'),
    'posts_left', greatest(public.rule('videos.posts_per_day') - public.videos_today('posts'), 0),
    'chats_left', greatest(public.rule('videos.chats_per_day') - public.videos_today('chats'), 0),
    'stories_left', greatest(public.rule('videos.stories_per_day') - public.videos_today('stories'), 0), 'seconds', 60)
   where auth.uid() is not null;
$$;

create or replace function public.video_guard()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare v public.videos; v_place text; v_who uuid; v_new jsonb; v_seconds int; v_w int; v_h int;
begin
  if tg_op = 'UPDATE' then
    if tg_table_name = 'messages' then
      if (to_jsonb(new)->>'deleted_at') is not null then
        if old.video is not null then perform public.videos_end(array[old.video->>'name']); end if;
        new.video := null; return new;
      end if;
    end if;
    new.video := old.video;
    return new;
  end if;
  if new.video is null then return new; end if;
  v_new := to_jsonb(new);
  v_place := case tg_table_name when 'messages' then 'chats' else tg_table_name end;
  v_who := coalesce(v_new->>'author_id', v_new->>'sender_id', v_new->>'profile_id')::uuid;
  if jsonb_typeof(new.video) <> 'object' or v_new->>'image_url' is null or v_new->'additional_image_urls' <> '[]'::jsonb
     or v_new->>'audio_url' is not null then raise exception 'video_bad'; end if;
  select * into v from public.videos where name = new.video->>'name' and place = v_place and profile_id = v_who
     and not used and gone_at is null and expires_at > now() for update;
  if not found or (v_place = 'chats' and split_part(v.name, '/', 2) <> v_new->>'chat_id') then raise exception 'video_bad'; end if;
  begin
    v_seconds := (new.video->>'seconds')::numeric::int; v_w := (new.video->>'w')::int; v_h := (new.video->>'h')::int;
  exception when others then raise exception 'video_bad';
  end;
  if v_seconds is null or v_seconds not between 0 and 62 or v_w is null or v_h is null or v_w not between 16 and 4096 or v_h not between 16 and 4096 then raise exception 'video_bad'; end if;
  update public.videos set used = true, expires_at = case v_place when 'stories' then now() + interval '24 hours'
      else now() + make_interval(days => public.rule(case v_place when 'posts' then 'videos.post_days' else 'videos.chat_days' end)) end
   where name = v.name returning * into v;
  new.video := jsonb_build_object('name', v.name, 'seconds', greatest(v_seconds, 1), 'w', v_w, 'h', v_h,
    'until', to_char(v.expires_at at time zone 'utc', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'));
  return new;
end $$;
revoke all on function public.video_guard() from public, anon, authenticated;
drop trigger if exists stories_video_guard on public.stories;   -- (runs after stories_before_insert)
create trigger stories_video_guard before insert or update on public.stories for each row execute function public.video_guard();
drop trigger if exists stories_video_dropped on public.stories;
create trigger stories_video_dropped after delete on public.stories for each row when (old.video is not null) execute function public.video_dropped();

create or replace function public.owner_videos_clean(p_place text default 'all', p_days int default 0, p_mb numeric default 0,
  p_person uuid default null, p_name text default null, p_do boolean default false)
returns jsonb language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare v_names text[]; v_bytes bigint;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_place is null or p_place not in ('all', 'posts', 'chats', 'stories') or p_days is null or p_days < 0 or p_mb is null or p_mb < 0 then raise exception 'video_bad'; end if;
  select coalesce(array_agg(name), '{}'), coalesce(sum(bytes), 0) into v_names, v_bytes from public.videos
   where gone_at is null and (p_place = 'all' or place = p_place) and created_at <= now() - make_interval(days => p_days)
     and bytes >= p_mb * 1048576 and (p_person is null or profile_id = p_person) and (p_name is null or name = p_name);
  if p_do and cardinality(v_names) > 0 then
    perform public.videos_end(v_names);
    perform public.audit('videos.clean', p_person, jsonb_build_object('place', p_place, 'older_than_days', p_days, 'over_mb', p_mb, 'count', cardinality(v_names), 'bytes', v_bytes));
  end if;
  return jsonb_build_object('count', cardinality(v_names), 'bytes', v_bytes, 'names', case when p_do then to_jsonb(v_names[1:1000]) else '[]' end);
end $$;

-- ------------------------------------------------------------------ deleting pictures
create table if not exists public.files_to_delete (
  id bigint generated always as identity primary key,
  names text[] not null,                      -- in the bucket `photos`
  tries int not null default 0, created_at timestamptz not null default now()
);
alter table public.files_to_delete enable row level security;
revoke all on public.files_to_delete from public, anon, authenticated;
grant select, delete on public.files_to_delete to service_role;

create index if not exists stories_ended on public.stories (expires_at);
-- deleting a story looks for the replies to it
create index if not exists messages_story_idx on public.messages (story_id) where story_id is not null;

-- The name of a picture in someone's own folder, or null when it is not one of theirs.
create or replace function porch_private.own_photo(p_url text, p_profile uuid)
returns text language sql immutable set search_path = '' as $$
  select n from (select split_part(substring(p_url from '/storage/v1/object/public/photos/(.+)$'), '?', 1) n) x where n like p_profile::text || '/%';
$$;

-- However a story goes (its 24 hours, its owner, staff), its picture goes too, and the replies in chats keep no copy of it.
create or replace function public.story_gone()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare n text := porch_private.own_photo(old.image_url, old.profile_id);
begin
  if n is null then return null; end if;
  -- the same file may be in use somewhere else
  if exists (select from public.stories where profile_id = old.profile_id and image_url = old.image_url)
     or exists (select from public.posts where author_id = old.profile_id and (image_url = old.image_url or additional_image_urls @> array[old.image_url]))
     or exists (select from public.comments where author_id = old.profile_id and image_url = old.image_url)
     or exists (select from public.profiles where id = old.profile_id and (avatar_url like old.image_url || '%' or cover_url like old.image_url || '%'))
     or exists (select from public.reports where reported_image = old.image_url) then return null; end if;
  delete from public.stored_files where bucket = 'photos' and name = n;
  insert into public.files_to_delete (names) values (array[n]);
  return null;
end $$;
create or replace function public.story_replies_forget()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if old.image_url is not null then
    update public.messages set story_ref = story_ref || jsonb_build_object('image_url', null, 'text', coalesce(nullif(story_ref->>'text', ''), 'Story'))
     where story_id = old.id and story_ref is not null;
  end if;
  return old;
end $$;
revoke all on function public.story_gone(), public.story_replies_forget() from public, anon, authenticated;
revoke all on function porch_private.own_photo(text, uuid) from public, anon, authenticated;
drop trigger if exists stories_gone on public.stories;
create trigger stories_gone after delete on public.stories for each row when (old.image_url is not null) execute function public.story_gone();
drop trigger if exists stories_replies_forget on public.stories;
create trigger stories_replies_forget before delete on public.stories for each row execute function public.story_replies_forget();

-- Every hour (a clock job): stories whose 24 hours are over and that nobody keeps in a highlight.
create or replace function public.expire_stories()
returns integer language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare n integer;
begin
  delete from public.stories where id in (
    select s.id from public.stories s where s.expires_at <= now()
       and not exists (select from public.story_highlight_items i where i.story_id = s.id) order by s.expires_at limit 500);
  get diagnostics n = row_count;
  -- files that could not be deleted: once more (for two days)
  with old as (delete from public.files_to_delete where created_at < now() - interval '50 minutes' returning names, tries)
  insert into public.files_to_delete (names, tries) select names, tries + 1 from old where tries < 48;
  return n;
end $$;
revoke all on function public.expire_stories() from public, anon, authenticated;
do $$ begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-old-stories', '13 * * * *', 'select public.expire_stories()');
  end if;
end $$;

-- The same webhook as messages (as 140 does for calls): its address and secret are copied from there, never shown.
do $$ declare d text;
begin
  select pg_get_triggerdef(t.oid) into d from pg_trigger t join pg_proc p on p.oid = t.tgfoid join pg_namespace n on n.oid = p.pronamespace
   where t.tgrelid = 'public.messages'::regclass and not t.tgisinternal and n.nspname = 'supabase_functions' and p.proname = 'http_request' limit 1;
  if d is null then raise notice 'no push webhook here: pictures of ended stories stay in storage'; return; end if;
  drop trigger if exists files_to_delete_push on public.files_to_delete;
  execute 'create trigger files_to_delete_push after insert on public.files_to_delete ' || substring(d from position('FOR EACH ROW' in d));
end $$;

revoke all on function public.file_add(text, text, bigint, text), public.my_video_room(), public.owner_videos_clean(text, int, numeric, uuid, text, boolean) from public, anon;
grant execute on function public.file_add(text, text, bigint, text), public.my_video_room(), public.owner_videos_clean(text, int, numeric, uuid, text, boolean) to authenticated;
commit;
notify pgrst, 'reload schema';
