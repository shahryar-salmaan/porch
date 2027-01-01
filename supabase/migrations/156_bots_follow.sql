-- Porch 156: bots can follow, and hear who follows them (the owner's wish). Safe to run more than once.
-- Never a stranger, or following would be a way to send everybody a notification: only its maker, someone who follows it,
-- someone it shares a chat with, other bots and pages. Their own choice of who may follow them counts as for people.
-- A bot and a person who follow each other don't become friends (sync_mutual_follows), so nothing for friends opens to it.
begin;

alter table porch_private.bot_events drop constraint if exists bot_events_kind_check;
alter table porch_private.bot_events add constraint bot_events_kind_check
  check (kind in ('mention', 'reply', 'comment', 'reaction', 'join', 'leave', 'added', 'follow'));

create or replace function public.bot_follow(p_key text, p_person uuid default null, p_username text default null, p_on boolean default true)
returns text language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); t public.profiles; v_status text; v_may boolean;
begin
  perform porch_private.bot_slow(v_bot, 'follows', 20);
  select * into t from public.profiles where id = p_person or (p_person is null and username = ltrim(lower(trim(p_username)), '@'));
  if t.id is null or t.id = v_bot or public.blocked_either(v_bot, t.id) then raise exception 'person not found'; end if;
  if not coalesce(p_on, true) then
    delete from public.follows where follower = v_bot and followee = t.id;
    return 'none';
  end if;
  select status into v_status from public.follows where follower = v_bot and followee = t.id;
  if v_status is not null then return v_status; end if;
  v_may := exists (select 1 from public.follows where follower = t.id and followee = v_bot and status = 'accepted');
  if not (t.is_bot or t.is_page or v_may
      or exists (select 1 from public.bots b join public.profile_owners o on o.owner_id = b.owner_id where b.profile_id = v_bot and o.profile_id = t.id)
      or exists (select 1 from public.chat_members a join public.chat_members b on b.chat_id = a.chat_id where a.profile_id = v_bot and b.profile_id = t.id)) then
    raise exception 'a bot can follow its maker, people who follow it or share a chat with it, bots and pages';
  end if;
  if not (t.follow_privacy = 'everyone' or (t.follow_privacy = 'following' and exists (select 1 from public.follows
       where follower = t.id and followee = v_bot and status = 'accepted'))) then
    raise exception 'they chose who can follow them';
  end if;
  if (select count(*) from public.follows where follower = v_bot and created_at > now() - interval '1 day') >= public.rule('bots.follows_per_day') then
    raise exception 'enough for today: at most % follows a day', public.rule('bots.follows_per_day');
  end if;
  insert into public.follows (follower, followee) values (v_bot, t.id) returning status into v_status;
  return v_status;
end $$;

create or replace function porch_private.on_follow_for_bots()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  if new.status = 'accepted' then perform porch_private.bot_event(new.followee, 'follow', new.follower); end if;
  return null;
exception when others then return null;   -- following must never fail because of a bot
end $$;
drop trigger if exists tell_bot_follow on public.follows;
create trigger tell_bot_follow after insert on public.follows for each row execute function porch_private.on_follow_for_bots();

do $$
declare d text := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
begin
  if d not like '%bots.follows_per_day%' then
    if position('    (''bots.photos_mb_per_day''' in d) = 0 then raise exception 'migration 156: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.photos_mb_per_day''', '    (''bots.follows_per_day'',       ''Bots'',         ''People a bot can follow a day'',    ''0 = bots can''''t follow anyone.'', 30, 0, 1000),
    (''bots.photos_mb_per_day''');
  end if;
end $$;

revoke all on function porch_private.on_follow_for_bots(), porch_private.rule_catalog() from public, anon, authenticated;
revoke all on function public.bot_follow(text, uuid, text, boolean) from public;
grant execute on function public.bot_follow(text, uuid, text, boolean) to anon, authenticated;
notify pgrst, 'reload schema';

commit;
