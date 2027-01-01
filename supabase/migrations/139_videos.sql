-- 139: short videos on posts and in chats. The files live only at Cloudflare (cloudflare/photos.js), and every video
-- has a last day: Porch deletes it by itself, so the space never fills up slowly.
--  * videos: which videos there are, whose, how big, until when. Nobody reads it directly.
--  * A post or message keeps its cover as a normal photo, so older apps show that; "video" beside it says the rest.
--    "until" is written by the database, never by the app.
--  * The limits are rules in the admin panel (066): how many, how long kept, how much room.
--  * Deleting a post or message ends its video at once. The helper deletes the files (videos_gone).
-- Safe to run again.
begin;
create table if not exists public.videos (
  name text primary key, place text not null check (place in ('posts', 'chats')), profile_id uuid not null,
  bytes bigint not null, created_at timestamptz not null default now(),
  used boolean not null default false,        -- a post or message has it
  expires_at timestamptz not null default now() + interval '1 day',   -- never used: gone after a day
  gone_at timestamptz
);
create index if not exists videos_person on public.videos (profile_id, created_at);
create index if not exists videos_until on public.videos (expires_at) where gone_at is null;
alter table public.videos enable row level security;
revoke all on public.videos from public, anon, authenticated;

-- The limits, beside the others in the admin panel under Rules (066): only the owner changes them.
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
    ('videos.post_days',            'Videos',       'A post''s video stays (days)',      'Counts for videos shared from now on.', 90, 1, 365),
    ('videos.chat_days',            'Videos',       'A chat''s video stays (days)',      'Counts for videos shared from now on.', 30, 1, 365),
    ('videos.room_gb',              'Videos',       'Room for all videos (GB)',          'New ones wait when it is full, so photos always have room. All files together have 9 GB.', 6, 1, 8)
$$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

alter table public.posts add column if not exists video jsonb;
alter table public.messages add column if not exists video jsonb;
grant select (video) on public.posts to authenticated;
create index if not exists messages_video_idx on public.messages ((video->>'name')) where video is not null;

-- How many videos one person (all their profiles together) added in the last day.
create or replace function public.videos_today(p_place text)
returns int language sql stable security definer set search_path = public, pg_temp as $$
  select count(*)::int from public.videos v
   where v.place = p_place and v.created_at > now() - interval '1 day'
     and v.profile_id in (select profile_id from public.profile_owners where owner_id = auth.uid());
$$;
revoke all on function public.videos_today(text) from public, anon, authenticated;

-- May I put this file here? As in 134, and now also videos: bucket "videos" for posts, a name ending in .mp4 for chats.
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
    v_place := case p_bucket when 'videos' then 'posts' else 'chats' end;
  else
    select * into b from storage.buckets where id = p_bucket;
    if not found or not (coalesce(p_type, '') = any (b.allowed_mime_types)) then return 'type'; end if;
    if p_bytes > b.file_size_limit then return 'big'; end if;
  end if;
  -- one at a time for each person, so many at once can't slip past the limit
  perform pg_advisory_xact_lock(hashtextextended('file_add:' || case when v_video then auth.uid() else v_folder end, 0));
  if v_video then
    if public.rule('videos.on') = 0 then return 'video_off'; end if;
    if public.videos_today(v_place) >= public.rule(case v_place when 'posts' then 'videos.posts_per_day' else 'videos.chats_per_day' end) then return 'video_limit'; end if;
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
    'chats_left', greatest(public.rule('videos.chats_per_day') - public.videos_today('chats'), 0), 'seconds', 60)
   where auth.uid() is not null;
$$;

-- Ends videos: their space is free, and the helper deletes the files.
create or replace function public.videos_end(p_names text[])
returns void language sql volatile security definer set search_path = public, pg_temp as $$
  with ended as (update public.videos set gone_at = now() where name = any (p_names) and gone_at is null returning name)
  delete from public.stored_files f using ended e where f.name = e.name and f.bucket in ('videos', 'chat-media');
$$;
revoke all on function public.videos_end(text[]) from public, anon, authenticated;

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
  v_place := case tg_table_name when 'posts' then 'posts' else 'chats' end;
  v_who := coalesce(v_new->>'author_id', v_new->>'sender_id')::uuid;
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
  update public.videos set used = true, expires_at = now() + make_interval(days => public.rule(case v_place when 'posts' then 'videos.post_days' else 'videos.chat_days' end))
   where name = v.name returning * into v;
  new.video := jsonb_build_object('name', v.name, 'seconds', greatest(v_seconds, 1), 'w', v_w, 'h', v_h,
    'until', to_char(v.expires_at at time zone 'utc', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'));
  return new;
end $$;
create or replace function public.video_dropped()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin perform public.videos_end(array[old.video->>'name']); return null; end $$;
revoke all on function public.video_guard(), public.video_dropped() from public, anon, authenticated;
drop trigger if exists posts_video_guard on public.posts;
create trigger posts_video_guard before insert or update on public.posts for each row execute function public.video_guard();
drop trigger if exists messages_video_guard on public.messages;
create trigger messages_video_guard before insert or update on public.messages for each row execute function public.video_guard();
drop trigger if exists posts_video_dropped on public.posts;
create trigger posts_video_dropped after delete on public.posts for each row when (old.video is not null) execute function public.video_dropped();
drop trigger if exists messages_video_dropped on public.messages;
create trigger messages_video_dropped after delete on public.messages for each row when (old.video is not null) execute function public.video_dropped();

-- The helper asks this: which of its video files should not exist (any more)? It tells nothing about the others.
create or replace function public.videos_gone(p_names text[])
returns text[] language sql stable security definer set search_path = public, pg_temp as $$
  select coalesce(array_agg(n), '{}') from unnest(p_names[1:1000]) n
   where not exists (select from public.videos v where v.name = n and v.gone_at is null and v.expires_at > now());
$$;

-- Every hour (a clock job): videos whose last day has passed.
create or replace function public.expire_videos()
returns void language plpgsql volatile security definer set search_path = public, pg_temp as $$
begin
  perform public.videos_end(array(select name from public.videos where gone_at is null and expires_at <= now() limit 5000));
  delete from public.videos where gone_at < now() - interval '2 days';
end $$;
revoke all on function public.expire_videos() from public, anon, authenticated;
do $$ begin
  if exists (select from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-old-videos', '27 * * * *', 'select public.expire_videos()');
  end if;
end $$;

-- Who may open a chat's video: as its other files. Added to the rules of 134, 102 and 096.
do $fix$
declare f regprocedure; d text; a text;
begin
  foreach f in array array['public.file_open(text[])', 'public.owner_viewing_file(text)', 'public.owner_investigating_file(text)']::regprocedure[] loop
    d := pg_get_functiondef(f);
    if position('m.video' in d) > 0 then continue; end if;
    a := case when f = 'public.file_open(text[])'::regprocedure then '(m.image_url = ''chat-media/'' || n or' else '(m.image_url = ''chat-media/'' || p_name or' end;
    if position(a in d) = 0 then raise exception 'file rule is not the expected version: nothing was changed'; end if;
    execute replace(d, a, replace(replace(a, '(m.image_url', '(m.video->>''name'' = ' || case when f = 'public.file_open(text[])'::regprocedure then 'n' else 'p_name' end || ' or m.image_url'), '((', '('));
  end loop;
  d := pg_get_functiondef('public.feed_posts_with_photos(text,timestamptz,int,uuid,uuid,bigint,int)'::regprocedure);
  if position('p.video' in d) = 0 then
    a := '''bookmark_id'', b.id,';
    if position(a in d) = 0 then raise exception 'feed function is not the expected version: nothing was changed'; end if;
    execute replace(d, a, '''video'', p.video, ' || a);
  end if;
end $fix$;

-- The owner's safety review shows videos beside the photos of a chat (096, owner_investigate_media, with one more column).
create or replace function public.owner_investigate_files(p_chat uuid, p_reason text, p_before bigint default null)
returns table (id bigint, sender_username text, sender_name text, photos text[], audio_url text, audio_ms bigint, created_at timestamptz, video jsonb)
language plpgsql security definer set search_path = public as $$
#variable_conflict use_column
begin
  perform porch_private.require_owner_investigation(p_reason);
  perform public.audit('chat.investigate_media', null, jsonb_build_object('chat', p_chat, 'reason', left(trim(p_reason), 500), 'before', p_before));
  return query
    select x.id, p.username, p.display_name,
           case when x.image_url is null then '{}'::text[] else array[x.image_url] || x.additional_image_urls end,
           x.audio_url, x.audio_ms::bigint, x.created_at, x.video
      from public.messages x left join public.profiles p on p.id = x.sender_id
     where x.chat_id = p_chat and x.deleted_at is null and (x.image_url is not null or x.audio_url is not null)
       and (x.expires_at is null or x.expires_at > statement_timestamp())
       and (p_before is null or x.id < p_before)
     order by x.id desc limit 60;
end;
$$;

-- The owner's Videos page: how much room, who uses it, the biggest ones on posts. From chats only totals.
create or replace function public.owner_videos()
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp as $$
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return jsonb_build_object(
    'room', public.rule('videos.room_gb') * 1073741824::bigint,
    'all_bytes', (select coalesce(sum(bytes), 0) from public.stored_files), 'all_room', 9 * 1073741824::bigint,
    'places', (select coalesce(jsonb_object_agg(place, j), '{}') from (select place, jsonb_build_object('count', count(*), 'bytes', sum(bytes),
        'ending', count(*) filter (where expires_at < now() + interval '7 days')) j from public.videos where gone_at is null group by place) x),
    'people', (select coalesce(jsonb_agg(to_jsonb(x) order by x.bytes desc), '[]') from (
        select p.id, p.username, p.display_name, p.avatar_url, count(*) as count, sum(v.bytes) as bytes
          from public.videos v join public.profiles p on p.id = v.profile_id where v.gone_at is null group by p.id order by sum(v.bytes) desc limit 10) x),
    'biggest', (select coalesce(jsonb_agg(to_jsonb(x) order by x.bytes desc), '[]') from (
        select v.name, v.bytes, v.created_at, v.expires_at, o.id as post_id, p.username, p.display_name, (o.video->>'seconds')::int as seconds
          from public.videos v join public.posts o on o.author_id = v.profile_id and o.video->>'name' = v.name join public.profiles p on p.id = v.profile_id
         where v.gone_at is null and v.place = 'posts' order by v.bytes desc limit 20) x));
end $$;

-- Cleaning up. p_do false only counts, so the page can say "this frees 1.2 GB" first.
create or replace function public.owner_videos_clean(p_place text default 'all', p_days int default 0, p_mb numeric default 0,
  p_person uuid default null, p_name text default null, p_do boolean default false)
returns jsonb language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare v_names text[]; v_bytes bigint;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if p_place is null or p_place not in ('all', 'posts', 'chats') or p_days is null or p_days < 0 or p_mb is null or p_mb < 0 then raise exception 'video_bad'; end if;
  select coalesce(array_agg(name), '{}'), coalesce(sum(bytes), 0) into v_names, v_bytes from public.videos
   where gone_at is null and (p_place = 'all' or place = p_place) and created_at <= now() - make_interval(days => p_days)
     and bytes >= p_mb * 1048576 and (p_person is null or profile_id = p_person) and (p_name is null or name = p_name);
  if p_do and cardinality(v_names) > 0 then
    perform public.videos_end(v_names);
    perform public.audit('videos.clean', p_person, jsonb_build_object('place', p_place, 'older_than_days', p_days, 'over_mb', p_mb, 'count', cardinality(v_names), 'bytes', v_bytes));
  end if;
  return jsonb_build_object('count', cardinality(v_names), 'bytes', v_bytes, 'names', case when p_do then to_jsonb(v_names[1:1000]) else '[]' end);
end $$;

revoke all on function public.my_video_room(), public.videos_gone(text[]), public.owner_investigate_files(uuid, text, bigint), public.owner_videos(),
  public.owner_videos_clean(text, int, numeric, uuid, text, boolean) from public, anon;
grant execute on function public.my_video_room(), public.videos_gone(text[]), public.owner_investigate_files(uuid, text, bigint), public.owner_videos(),
  public.owner_videos_clean(text, int, numeric, uuid, text, boolean) to authenticated;
grant execute on function public.videos_gone(text[]) to anon;   -- the helper's hourly round has no sign-in
commit;
notify pgrst, 'reload schema';
