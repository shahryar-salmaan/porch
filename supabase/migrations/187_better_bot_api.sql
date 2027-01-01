-- 187: a better Porch Bot API. Safe to re-run.
--  * a bot hears who voted in its own polls (`vote`) and can ask for the result or end the poll (bot_poll)
--  * comments and posts take a mark of their own (p_once) like messages, so a bot may safely try again when it got no answer
--  * p_limit counts messages and the other things together (it gave up to twice as many)
--  * a bot called by editing a post or comment hears it; one whose name was taken out again before it heard of it doesn't
--  * the apps ask how many more bots somebody may make, instead of thinking it is always 3
begin;

-- ------------------------------------------------------------------ polls
alter table porch_private.bot_events drop constraint if exists bot_events_kind_check;
alter table porch_private.bot_events add constraint bot_events_kind_check
  check (kind in ('mention', 'reply', 'comment', 'reaction', 'join', 'leave', 'added', 'follow', 'vote'));

/** The choices of a poll with how many picked each. Who picked what: only in bot_poll, for its own polls. */
create or replace function porch_private.bot_poll_json(p_message bigint)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('multi', (m.poll->>'multi')::boolean, 'ended', (m.poll->>'ended')::boolean,
      'voters', (select count(*) from jsonb_object_keys(m.poll->'votes')),
      'options', (select jsonb_agg(jsonb_build_object('text', o.words,
          'votes', (select count(*) from jsonb_each(m.poll->'votes') v where v.value @> to_jsonb(o.n::int - 1))) order by o.n)
        from jsonb_array_elements_text(m.poll->'options') with ordinality o(words, n)))
    from public.messages m where m.id = p_message and m.poll is not null and m.deleted_at is null
$$;

create or replace function porch_private.on_vote_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_who uuid;
begin
  -- a vote that goes because its profile is being deleted is nothing to tell
  if pg_trigger_depth() > 1 or not exists (select 1 from public.bots where profile_id = new.sender_id) then return null; end if;
  for v_who in select coalesce(n.key, o.key)::uuid from jsonb_each(new.poll->'votes') n full join jsonb_each(old.poll->'votes') o on o.key = n.key
                where n.value is distinct from o.value loop
    -- changed their mind before the bot heard of it: it gets the newest choice anyway
    if not exists (select 1 from porch_private.bot_events where message_id = new.id and person = v_who and kind = 'vote' and receipt is null) then
      perform porch_private.bot_event(new.sender_id, 'vote', v_who, new.chat_id, new.id);
    end if;
  end loop;
  return null;
end $$;
drop trigger if exists votes_for_bots on public.messages;
create trigger votes_for_bots after update of poll on public.messages for each row
  when (old.poll is not null and new.poll is not null and old.poll->'votes' is distinct from new.poll->'votes')
  execute function porch_private.on_vote_for_bots();

/** The result of its own poll, with who picked what (everyone in that chat sees the same). p_end closes it. */
create or replace function public.bot_poll(p_key text, p_message bigint, p_end boolean default false)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); m public.messages; v jsonb;
begin
  perform porch_private.bot_slow(v_bot, 'questions', 60);
  select * into m from public.messages where id = p_message and sender_id = v_bot and poll is not null and deleted_at is null
     and (expires_at is null or expires_at > now()) and public.can_send(chat_id, v_bot) for update;
  if not found then raise exception 'not a poll of this bot'; end if;
  if p_end then update public.messages set poll = jsonb_set(poll, '{ended}', 'true') where id = p_message and not (poll->>'ended')::boolean; end if;
  v := porch_private.bot_poll_json(p_message);
  return v || jsonb_build_object('id', p_message, 'text', m.body, 'options', (select jsonb_agg(o.j || jsonb_build_object('people', coalesce((
      select jsonb_agg(jsonb_build_object('id', p.id, 'username', p.username, 'name', p.display_name) order by p.username)
        from jsonb_each(m.poll->'votes') x join public.profiles p on p.id = x.key::uuid
       where x.value @> to_jsonb(o.n::int - 1) and not public.blocked_either(v_bot, p.id)), '[]'::jsonb)) order by o.n)
    from jsonb_array_elements(v->'options') with ordinality o(j, n)));
end $$;

-- ------------------------------------------------------------------ comments and posts that arrive once
create table if not exists porch_private.bot_once (
  bot uuid not null references public.bots(profile_id) on delete cascade,
  what text not null,
  once uuid not null,
  id bigint,
  at timestamptz not null default now(),
  primary key (bot, what, once)
);
alter table porch_private.bot_once enable row level security;
revoke all on porch_private.bot_once from public, anon, authenticated;
create index if not exists bot_once_at on porch_private.bot_once (at);

/** Was this already done? Its number, or null the first time. A second try waits for the first one that is still running. */
create or replace function porch_private.bot_again(p_bot uuid, p_what text, p_once uuid)
returns bigint language plpgsql security definer set search_path = '' as $$
begin
  insert into porch_private.bot_once (bot, what, once) values (p_bot, p_what, p_once) on conflict do nothing;
  if found then return null; end if;
  return (select id from porch_private.bot_once where bot = p_bot and what = p_what and once = p_once);
end $$;

-- p_once has no usual value: without it the older functions answer, as before.
create or replace function public.bot_comment(p_key text, p_post bigint, p_text text, p_once uuid, p_reply_to bigint default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if p_once is not null then v_id := porch_private.bot_again(v_bot, 'comment', p_once); end if;
  if v_id is not null then return v_id; end if;
  v_id := public.bot_comment(p_key => p_key, p_post => p_post, p_text => p_text, p_reply_to => p_reply_to);
  update porch_private.bot_once set id = v_id where bot = v_bot and what = 'comment' and once = p_once;
  return v_id;
end $$;

create or replace function public.bot_post(p_key text, p_once uuid, p_text text default '', p_photo text default null)
returns bigint language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_id bigint;
begin
  if p_once is not null then v_id := porch_private.bot_again(v_bot, 'post', p_once); end if;
  if v_id is not null then return v_id; end if;
  v_id := public.bot_post(p_key => p_key, p_text => p_text, p_photo => p_photo);
  update porch_private.bot_once set id = v_id where bot = v_bot and what = 'post' and once = p_once;
  return v_id;
end $$;

do $$
declare d text := replace(pg_get_functiondef('porch_private.tidy_daily()'::regprocedure), chr(13), '');
begin
  if d not like '%bot_once%' then
    if position('  delete from porch_private.bot_events' in d) = 0 then raise exception 'migration 187: tidy_daily looks different'; end if;
    execute replace(d, '  delete from porch_private.bot_events', '  delete from porch_private.bot_once where at < now() - interval ''1 day'';
  delete from porch_private.bot_events');
  end if;
end $$;

-- ------------------------------------------------------------------ called by editing
create or replace function porch_private.on_edit_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_bot uuid; v_post bigint; v_comment bigint;
begin
  if tg_table_name = 'posts' then v_post := new.id; else v_comment := new.id; v_post := (to_jsonb(new)->>'post_id')::bigint; end if;
  for v_bot in select b.profile_id from public.profiles p join public.bots b on b.profile_id = p.id
                where p.username in (select public.mentioned_usernames(new.body) except select public.mentioned_usernames(old.body))
                  and p.id <> new.author_id and public.can_see_post_as(p.id, v_post) loop
    -- an answer to the bot was heard already
    continue when v_comment is not null and exists (select 1 from public.comments c where c.id = (to_jsonb(new)->>'reply_to')::bigint and c.author_id = v_bot);
    continue when exists (select 1 from porch_private.bot_events e where e.bot = v_bot and e.kind = 'mention' and e.post_id = v_post and e.comment_id is not distinct from v_comment);
    -- so that it may answer there (porch_private.bot_called)
    if v_comment is null then
      insert into public.mentions (mentioned, author, post_id) values (v_bot, new.author_id, v_post)
      on conflict (post_id, mentioned) where post_id is not null do update set created_at = now();
    else
      insert into public.mentions (mentioned, author, comment_id) values (v_bot, new.author_id, v_comment)
      on conflict (comment_id, mentioned) where comment_id is not null do update set created_at = now();
    end if;
    perform porch_private.bot_event(v_bot, 'mention', new.author_id, p_post => v_post, p_comment => v_comment);
  end loop;
  return null;
end $$;
drop trigger if exists edited_posts_for_bots on public.posts;
create trigger edited_posts_for_bots after update of body on public.posts for each row
  when (new.body is distinct from old.body and new.body like '%@%') execute function porch_private.on_edit_for_bots();
drop trigger if exists edited_comments_for_bots on public.comments;
create trigger edited_comments_for_bots after update of body on public.comments for each row
  when (new.body is distinct from old.body and new.body like '%@%') execute function porch_private.on_edit_for_bots();

-- ------------------------------------------------------------------ what's new
create or replace function public.bot_updates(p_key text, p_after text default null, p_limit int default 50)
returns jsonb language plpgsql volatile security definer set search_path = '' as $$
declare
  v_bot uuid := public.bot_from_key(p_key);
  v_base constant bigint := 1000000000000000;
  v_name text; v_m bigint; v_e bigint; v_max int := least(greatest(coalesce(p_limit, 50), 1), 100);
  v_out jsonb; v_ids bigint[]; v_events bigint[]; v_old boolean; v_more boolean;
begin
  perform porch_private.bot_slow(v_bot, 'updates', public.rule('bots.asks_per_minute'));
  if p_after is null then
    -- Starting without a cursor intentionally skips everything visible now.
    with cleared as (delete from porch_private.bot_mail where bot=v_bot)
    delete from porch_private.bot_events where bot=v_bot;
    return jsonb_build_object('next', v_base || '.' || v_base,
      'more', false, 'live', porch_private.bot_channel(v_bot), 'updates', '[]'::jsonb);
  end if;
  if p_after !~ '^\d{1,18}\.\d{1,18}$' then raise exception 'p_after must be the "next" from your last answer'; end if;
  v_m := split_part(p_after, '.', 1)::bigint; v_e := split_part(p_after, '.', 2)::bigint;
  v_old := v_m < v_base;
  if not v_old and v_e >= v_base
     and not exists (select 1 from porch_private.bot_mail where bot=v_bot)
     and not exists (select 1 from porch_private.bot_events where bot=v_bot) then
    return jsonb_build_object('next', p_after, 'more', false,
      'live', porch_private.bot_channel(v_bot), 'updates', '[]'::jsonb);
  end if;
  delete from porch_private.bot_mail where bot=v_bot and receipt <= v_m;
  delete from porch_private.bot_events where bot=v_bot and receipt <= v_e;
  if v_e < v_base then
    update porch_private.bot_events set receipt=null where bot=v_bot and receipt<v_base;
    v_e := v_base;
  end if;

  if v_old then
    -- Only the pre-cutover rows lack mail. Never advance past an unread legacy page.
    select array_agg(id order by id) into v_ids from (
      select m.id from public.chat_members cm
      cross join lateral (
        select x.id from public.messages x where x.chat_id=cm.chat_id and x.id>v_m
          and x.kind='text' and x.deleted_at is null and x.created_at>=cm.joined_at
          and (x.expires_at is null or x.expires_at>statement_timestamp())
          and x.sender_id is not null and not exists (select 1 from public.bots b where b.profile_id=x.sender_id)
          and not exists (select 1 from porch_private.bot_mail q where q.bot=v_bot and q.message_id=x.id)
        order by x.id limit v_max
      ) m where cm.profile_id=v_bot order by m.id limit v_max
    ) old_page;
    v_old := v_ids is not null;
    if not v_old then v_m := v_base; end if;
  end if;

  -- What a lost answer had comes first again. Messages and the other things share the one limit, oldest first;
  -- inside each list the order of its own numbers is kept, so what is left over is never counted as heard.
  if not v_old then
    with mail as (
      select message_id as id, receipt, added_at as at from porch_private.bot_mail where bot=v_bot
       order by receipt nulls last, message_id limit v_max
    ), happened as (
      select id, receipt, created_at as at from porch_private.bot_events where bot=v_bot
       order by receipt nulls last, id limit v_max
    ), numbered as (
      select 1 as list, id, receipt, at, row_number() over (order by receipt nulls last, id) as n from mail
      union all
      select 2, id, receipt, at, row_number() over (order by receipt nulls last, id) from happened
    ), merged as (
      select list, id, n from (
        select list, id, n, receipt is null as fresh, max(at) over (partition by list order by n) as at from numbered
      ) x order by fresh, at, list, n limit v_max
    )
    select coalesce(array_agg(id order by n) filter (where list=1), '{}'), coalesce(array_agg(id order by n) filter (where list=2), '{}')
      into v_ids, v_events from merged;
    if cardinality(v_ids)>0 then
      -- Number rows separately so a retry with a smaller limit cannot acknowledge the tail.
      update porch_private.bot_mail q set receipt=v_m+p.n
        from unnest(v_ids) with ordinality p(id,n)
       where q.bot=v_bot and q.message_id=p.id;
      v_m := v_m + cardinality(v_ids);
    end if;
    v_more := cardinality(v_ids)+cardinality(v_events)=v_max;
  else
    v_m := v_ids[cardinality(v_ids)];
    select array(select id from porch_private.bot_events where bot=v_bot
                 order by receipt nulls last, id limit v_max) into v_events;
    v_more := true;
  end if;
  if cardinality(v_events)>0 then
    update porch_private.bot_events q set receipt=v_e+p.n
      from unnest(v_events) with ordinality p(id,n)
     where q.bot=v_bot and q.id=p.id;
    v_e := v_e + cardinality(v_events);
  end if;
  if cardinality(v_ids)=0 and cardinality(v_events)=0 then
    v_out := '[]'::jsonb;
  else
    select username into v_name from public.profiles where id=v_bot;
    with sure as (
      select m.*, cm.joined_at from public.messages m
        join public.chat_members cm on cm.chat_id=m.chat_id and cm.profile_id=v_bot
       where m.id=any(v_ids) and m.kind='text' and m.deleted_at is null and m.created_at>=cm.joined_at
         and (m.expires_at is null or m.expires_at>statement_timestamp())
         and m.sender_id is not null and not exists (select 1 from public.bots b where b.profile_id=m.sender_id)
    ), msgs as (
      select s.*, c.kind as chat_kind, c.name as chat_name, (c.kind = 'direct' or v_name in (select public.mentioned_usernames(s.body))
               or exists (select 1 from public.messages q where q.id = s.reply_to and q.sender_id = v_bot)) as for_me
        from sure s join public.chats c on c.id = s.chat_id
    ), happened as materialized (
      select e.id, e.person, e.chat_id, e.message_id, e.post_id, e.comment_id, e.emoji, e.created_at, k.kind
        from porch_private.bot_events e
        -- its name was taken out again before it heard of it: then it is what it still is, or nothing
        cross join lateral (select case
          when e.kind <> 'mention' or v_name in (select public.mentioned_usernames(coalesce(
                 (select c.body from public.comments c where c.id = e.comment_id), case when e.comment_id is null then (select p.body from public.posts p where p.id = e.post_id) end)))
            then e.kind
          when exists (select 1 from public.comments c join public.comments a on a.id = c.reply_to where c.id = e.comment_id and a.author_id = v_bot) then 'reply'
          when e.comment_id is not null and exists (select 1 from public.posts p where p.id = e.post_id and p.author_id = v_bot) then 'comment' end as kind) k
       where e.bot = v_bot and e.id=any(v_events) and k.kind is not null
    ), everything as (
      select created_at as at, id, jsonb_strip_nulls(jsonb_build_object('type', 'message', 'at', created_at, 'for_me', for_me,
          'chat', jsonb_build_object('id', chat_id, 'kind', chat_kind, 'name', chat_name),
          'from', porch_private.bot_person(sender_id),
          'message', jsonb_build_object('id', id, 'text', body, 'forwarded', forwarded, 'poll', case when poll is not null then porch_private.bot_poll_json(id) end,
            'photos', case when image_url is null then '[]'::jsonb else to_jsonb(array[image_url] || additional_image_urls) end,
            'kind', case when video is not null then 'video' when audio_url is not null then 'voice' when poll is not null then 'poll' when call is not null then 'call'
                         when coins is not null then 'coins' when image_url is not null then 'photo' else 'text' end,
            'reply_to', case when reply_to is not null then porch_private.bot_quote_json(v_bot, reply_to, case when for_me then '-infinity' else joined_at end) end))) as j
        from msgs
      union all
      select created_at, id, jsonb_strip_nulls(jsonb_build_object('type', kind, 'at', created_at, 'for_me', kind <> 'join' and kind <> 'leave',
          'from', porch_private.bot_person(person), 'emoji', emoji, 'message', case when message_id is not null then jsonb_build_object('id', message_id, 'poll', case when kind = 'vote' then porch_private.bot_poll_json(message_id) end) end,
          'choices', case when kind = 'vote' then (select coalesce(m.poll #> array['votes', person::text], '[]'::jsonb) from public.messages m where m.id = message_id) end,
          'chat', (select jsonb_build_object('id', c.id, 'kind', c.kind, 'name', c.name) from public.chats c where c.id = chat_id),
          'post', porch_private.bot_post_json(v_bot, post_id), 'comment', porch_private.bot_comment_json(v_bot, comment_id),
          'reply_to', (select porch_private.bot_comment_json(v_bot, c.reply_to) from public.comments c where c.id = comment_id)))
        from happened h
       -- since then taken out of the chat, or the post is no longer for it to see
       where (h.chat_id is null or exists (select 1 from public.chat_members cm where cm.chat_id = h.chat_id and cm.profile_id = v_bot))
         and (h.post_id is null or public.can_see_post_as(v_bot, h.post_id))
    )
    select coalesce(jsonb_agg(j order by at,id),'[]'::jsonb) into v_out from everything;
  end if;
  return jsonb_build_object('next', v_m || '.' || v_e, 'more', v_more,
    'live', porch_private.bot_channel(v_bot), 'updates', v_out);
end $$;

-- ------------------------------------------------------------------ for the apps
/** How many more bots you may make (the rule bots.per_person); create_bot checks it again. */
create or replace function public.my_bot_room()
returns int language sql stable security definer set search_path = '' as $$
  select greatest(0, public.rule('bots.per_person') - (select count(*)::int from public.bots where owner_id = auth.uid()))
$$;

-- ------------------------------------------------------------------ who may call what
do $$
declare f text;
begin
  foreach f in array array['bot_updates(text,text,int)', 'bot_poll(text,bigint,boolean)', 'bot_comment(text,bigint,text,uuid,bigint)', 'bot_post(text,uuid,text,text)'] loop
    execute format('revoke all on function public.%s from public, anon, authenticated', f);
    execute format('grant execute on function public.%s to anon, authenticated', f);   -- the key inside decides
  end loop;
end $$;
revoke all on function public.my_bot_room() from public, anon;
grant execute on function public.my_bot_room() to authenticated;
revoke all on function porch_private.bot_poll_json(bigint), porch_private.on_vote_for_bots(), porch_private.bot_again(uuid, text, uuid),
  porch_private.on_edit_for_bots(), porch_private.tidy_daily() from public, anon, authenticated;

notify pgrst, 'reload schema';
commit;
