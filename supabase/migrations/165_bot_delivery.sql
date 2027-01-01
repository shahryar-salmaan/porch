-- 165: A sequence number is allocated before commit. A later number can arrive first.
-- Queue IDs only. The reader assigns a receipt to the visible page, under the existing
-- per-bot lock in bot_slow. Only the next acknowledged receipt removes those exact rows.
begin;

create table if not exists porch_private.bot_mail (
  bot uuid not null references public.bots(profile_id) on delete cascade,
  message_id bigint not null references public.messages(id) on delete cascade,
  receipt bigint,
  added_at timestamptz not null default now(),
  primary key (bot, message_id)
);
alter table porch_private.bot_mail enable row level security;
revoke all on porch_private.bot_mail from public, anon, authenticated;
create index if not exists bot_mail_message on porch_private.bot_mail(message_id);
create index if not exists bot_mail_page on porch_private.bot_mail(bot,receipt,message_id);

-- Only rows already present at cutover can have been returned by the old API.
do $$
begin
  if not exists (select 1 from pg_attribute where attrelid='porch_private.bot_events'::regclass
                 and attname='receipt' and not attisdropped) then
    alter table porch_private.bot_events add column receipt bigint;
    update porch_private.bot_events set receipt=id;
  end if;
end $$;
create index if not exists bot_events_page on porch_private.bot_events(bot,receipt,id);

-- A bot that is switched off never says "heard": what waits longer than three days goes, like its other events.
do $$
declare d text := replace(pg_get_functiondef('porch_private.tidy_daily()'::regprocedure), chr(13), '');
begin
  if d not like '%bot_mail%' then
    if position('  delete from porch_private.bot_events' in d) = 0 then raise exception 'migration 165: tidy_daily looks different'; end if;
    execute replace(d, '  delete from porch_private.bot_events', '  delete from porch_private.bot_mail where added_at < now() - interval ''3 days'';
  delete from porch_private.bot_events');
  end if;
end $$;
revoke all on function porch_private.tidy_daily() from public, anon, authenticated;

-- Keep inserts and the switch to the new trigger on the same side of the cutover.
lock table public.messages in share row exclusive mode;
create or replace function porch_private.on_message_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
declare v_bot uuid;
begin
  for v_bot in select b.profile_id from public.chat_members cm join public.bots b on b.profile_id = cm.profile_id
                where cm.chat_id = new.chat_id and cm.profile_id is distinct from new.sender_id
                  and new.created_at >= cm.joined_at loop
    if exists (select 1 from public.bots where profile_id = new.sender_id) then return null; end if;
    insert into porch_private.bot_mail(bot,message_id) values(v_bot,new.id);
    perform porch_private.bot_tell(v_bot);
  end loop;
  return null;
end $$;
revoke all on function porch_private.on_message_for_bots() from public, anon, authenticated;

-- B39: UPDATE OF fires even when the value did not change.
drop trigger if exists reactions_for_bots on public.message_reactions;
create trigger reactions_for_bots after insert on public.message_reactions
  for each row execute function porch_private.on_reaction_for_bots();
drop trigger if exists changed_reactions_for_bots on public.message_reactions;
create trigger changed_reactions_for_bots after update of emoji on public.message_reactions
  for each row when (old.emoji is distinct from new.emoji) execute function porch_private.on_reaction_for_bots();

-- Same two decimal fields. Reserve a high range for page receipts so old cursors
-- can drain pre-migration messages incrementally, without copying chat history.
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

  -- Retry a lost response ahead of newly committed rows, including lower IDs.
  if not v_old then
    select array(select message_id from porch_private.bot_mail where bot=v_bot
                 order by receipt nulls last, message_id limit v_max) into v_ids;
    if cardinality(v_ids)>0 then
      -- Number rows separately so a retry with a smaller limit cannot acknowledge the tail.
      update porch_private.bot_mail q set receipt=v_m+p.n
        from unnest(v_ids) with ordinality p(id,n)
       where q.bot=v_bot and q.message_id=p.id;
      v_m := v_m + cardinality(v_ids);
    end if;
  else
    v_m := v_ids[cardinality(v_ids)];
  end if;
  select array(select id from porch_private.bot_events where bot=v_bot
               order by receipt nulls last, id limit v_max) into v_events;
  if cardinality(v_events)>0 then
    update porch_private.bot_events q set receipt=v_e+p.n
      from unnest(v_events) with ordinality p(id,n)
     where q.bot=v_bot and q.id=p.id;
    v_e := v_e + cardinality(v_events);
  end if;
  v_more := v_old or cardinality(v_ids)=v_max or cardinality(v_events)=v_max;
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
      select e.* from porch_private.bot_events e where e.bot = v_bot and e.id=any(v_events)
    ), everything as (
      select created_at as at, id, jsonb_strip_nulls(jsonb_build_object('type', 'message', 'at', created_at, 'for_me', for_me,
          'chat', jsonb_build_object('id', chat_id, 'kind', chat_kind, 'name', chat_name),
          'from', porch_private.bot_person(sender_id),
          'message', jsonb_build_object('id', id, 'text', body, 'forwarded', forwarded,
            'photos', case when image_url is null then '[]'::jsonb else to_jsonb(array[image_url] || additional_image_urls) end,
            'kind', case when video is not null then 'video' when audio_url is not null then 'voice' when poll is not null then 'poll' when call is not null then 'call'
                         when coins is not null then 'coins' when image_url is not null then 'photo' else 'text' end,
            'reply_to', case when reply_to is not null then porch_private.bot_quote_json(v_bot, reply_to, case when for_me then '-infinity' else joined_at end) end))) as j
        from msgs
      union all
      select created_at, id, jsonb_strip_nulls(jsonb_build_object('type', kind, 'at', created_at, 'for_me', kind <> 'join' and kind <> 'leave',
          'from', porch_private.bot_person(person), 'emoji', emoji, 'message', case when message_id is not null then jsonb_build_object('id', message_id) end,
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
revoke all on function public.bot_updates(text,text,int) from public, anon, authenticated;
grant execute on function public.bot_updates(text,text,int) to anon, authenticated;
notify pgrst, 'reload schema';
commit;
