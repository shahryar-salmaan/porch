-- 203: the owner can take one of their own bots into the staff (the owner's wish, 2 Jan 2027: Lily). Safe to re-run.
-- A bot is not a person: what people write to it can fool it. So it never gets a staff role or a staff member's powers, only
-- the three things below, and the database keeps the limits, whatever the bot was talked into:
--   * it sees only REPORTED posts and comments that everybody can see anyway. Never reported messages, profiles, posts for
--     friends or in groups, and never who reported. Of those it is told only how many wait.
--   * it can only answer such a report: leave it, remove it, or remove it and stop the person from posting and commenting for a day.
--     Never staff, official profiles or people nobody reported. Never suspending or banning.
--   * a few a day (bots.staff_per_day); each one is in the audit log under the bot's own name, and the owner can undo it there.
-- Only a bot made by the owner themself, switched on and off by the owner only.
begin;

do $$
declare d text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if position('bots.staff_per_day' in d) = 0 then
    if position('    (''bots.on''' in d) = 0 then raise exception 'migration 203: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', $r$    ('bots.staff_per_day',         'Bots',         'Reports your staff bot can answer a day', 'Only a bot you took into the staff. 0 = none.', 10, 0, 200),
    ('bots.on'$r$);
  end if;
  d := replace(pg_get_functiondef('public.staff_bots()'::regprocedure), chr(13), '');
  if position('may_be_staff' in d) = 0 then
    if position('''running'', x.running, ''paused''' in d) = 0 then raise exception 'migration 203: staff_bots looks different'; end if;
    execute replace(d, '''running'', x.running, ''paused''', $r$'may_be_staff', public.staff_role() = 'owner' and x.owner_id = auth.uid(), 'staff', exists (select 1 from porch_private.bot_staff s where s.bot = x.profile_id),
        'running', x.running, 'paused'$r$);
  end if;
end $$;

create table if not exists porch_private.bot_staff (
  bot uuid primary key references public.profiles(id) on delete cascade,
  given_at timestamptz not null default now()
);
alter table porch_private.bot_staff enable row level security;
revoke all on porch_private.bot_staff from public, anon, authenticated;

/** The owner takes a bot of their own into the staff, or out of it. */
create or replace function public.set_bot_staff(p_bot uuid, p_on boolean)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  if not exists (select 1 from public.bots where profile_id = p_bot and owner_id = auth.uid()) then raise exception 'not_allowed'; end if;
  if coalesce(p_on, false) then insert into porch_private.bot_staff (bot) values (p_bot) on conflict do nothing;
  else delete from porch_private.bot_staff where bot = p_bot; end if;
  if found then perform public.audit(case when p_on then 'bot.staff_on' else 'bot.staff_off' end, p_bot); end if;
end $$;

/** The bot behind this key, when it is staff and its maker still is the owner. */
create or replace function porch_private.staff_bot(p_key text)
returns uuid language plpgsql stable security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key);
begin
  if not exists (select 1 from porch_private.bot_staff s join public.bots b on b.profile_id = s.bot
                   join public.staff_roles r on r.owner_id = b.owner_id and r.role = 'owner' where s.bot = v_bot) then
    raise exception 'this bot is not staff';
  end if;
  return v_bot;
end $$;

/** What a staff bot may look at and answer: something everybody can see, by somebody who is neither staff nor official. */
create or replace function porch_private.for_staff_bot(r public.reports, p_bot uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select r.message_id is null and r.profile_id is null and exists (
    select 1 from public.posts p join public.profiles a on a.id = p.author_id
     where p.id = coalesce(r.post_id, (select c.post_id from public.comments c where c.id = r.comment_id and c.author_id = r.reported_author))
       and p.audience = 'public' and p.community_id is null and not a.is_private)
    and r.reported_author is not null and r.reported_author <> p_bot
    and public.staff_role_of(r.reported_author) is null
    and not exists (select 1 from public.profiles x where x.id = r.reported_author and x.verified in ('official', 'staff', 'government'))
$$;

/** Open reports for a staff bot, oldest first, and how many wait that only people may read. Never who reported. */
create or replace function public.bot_staff_reports(p_key text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := porch_private.staff_bot(p_key);
begin
  perform porch_private.bot_slow(v_bot, 'reports', 10);
  return (with o as materialized (select r.*, porch_private.for_staff_bot(r, v_bot) as may from public.reports r where not r.resolved order by r.id limit 200)
    select jsonb_build_object('others', (select count(*) from o where not may), 'reports', coalesce((select jsonb_agg(x order by x.id) from (
      -- one line for a post or comment, however many people reported it
      select distinct on (o.post_id, o.comment_id) o.id, case when o.post_id is not null then 'post' else 'comment' end as kind, o.post_id as post, o.comment_id as comment,
        o.category, o.reason, left(coalesce(p.body, c.body, ''), 2000) as text,
        coalesce(p.image_url, c.image_url, to_jsonb(p) ->> 'video') is not null as photo,
        a.username, a.display_name as name, count(*) over (partition by o.post_id, o.comment_id) as times, o.created_at
        from o left join public.posts p on p.id = o.post_id left join public.comments c on c.id = o.comment_id join public.profiles a on a.id = o.reported_author
       where o.may order by o.post_id, o.comment_id, o.id limit 20) x), '[]')));
end $$;

/** Answers a report: 'dismiss', 'remove', or 'limit' (remove, and no posts or comments for a day). Gives back what was done. */
create or replace function public.bot_staff_answer(p_key text, p_report bigint, p_action text, p_why text default '')
returns text language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := porch_private.staff_bot(p_key); r public.reports; v_why text := left(trim(coalesce(p_why, '')), 200); v_text text; v_limited boolean := false;
begin
  perform porch_private.bot_slow(v_bot, 'report answers', 10);
  if p_action not in ('dismiss', 'remove', 'limit') or p_action is null then raise exception 'dismiss, remove or limit'; end if;
  if p_action <> 'dismiss' and v_why = '' then raise exception 'say why: the person reads it'; end if;
  perform pg_advisory_xact_lock(hashtextextended('bot_staff:' || v_bot, 0));
  if (select count(*) from public.audit_log where actor_profile = v_bot and action in ('report.remove', 'report.dismiss') and created_at > now() - interval '1 day')
     >= public.rule('bots.staff_per_day') then raise exception 'enough for today: people do the rest'; end if;
  select * into r from public.reports where id = p_report for update;
  if r.id is null or r.resolved then raise exception 'this report is answered already'; end if;
  if not porch_private.for_staff_bot(r, v_bot) then raise exception 'only people can answer this report'; end if;

  -- every open report about the same thing, before it is deleted: that empties their post_id and comment_id
  update public.reports set resolved = true, resolved_at = now(), resolution = case when p_action = 'dismiss' then 'dismiss' else 'remove' end || case when v_why = '' then '' else ': ' || v_why end
   where id = p_report or (not resolved and (post_id = r.post_id or comment_id = r.comment_id));
  if p_action <> 'dismiss' then
    if r.post_id is not null then
      select body into v_text from public.posts where id = r.post_id;
      perform porch_private.keep_removed('post', r.post_id); delete from public.posts where id = r.post_id;
      perform public.removal_notice(r.reported_author, 'post', v_text, v_why);
    else
      select body into v_text from public.comments where id = r.comment_id;
      perform porch_private.keep_removed('comment', r.comment_id); delete from public.comments where id = r.comment_id;
      perform public.removal_notice(r.reported_author, 'comment', v_text, v_why);
    end if;
  end if;
  insert into public.audit_log (actor_profile, action, target_profile, target_owner, details)
  values (v_bot, case when p_action = 'dismiss' then 'report.dismiss' else 'report.remove' end, r.reported_author, public.owner_of(r.reported_author),
    jsonb_build_object('report_id', p_report, 'post_id', r.post_id, 'comment_id', r.comment_id, 'message_id', null, 'note', v_why));

  -- a limit somebody from the staff set stays as it is
  if p_action = 'limit' and not exists (select 1 from public.restrictions where profile_id = r.reported_author and (until is null or until > now())) then
    v_limited := true;
    insert into public.restrictions (profile_id, no_messages, no_comments, no_posts, until, reason, told, set_by)
    values (r.reported_author, false, true, true, now() + interval '1 day', v_why, v_why, v_bot)
    on conflict (profile_id) do update set no_messages = false, no_comments = true, no_posts = true, until = excluded.until, reason = excluded.reason, told = excluded.told, set_by = excluded.set_by, created_at = now();
    perform public.give_notice(r.reported_author, 'message', 'Account restrictions', 'You can''t ' || porch_private.limit_words(false, true, true) || E' for 1 day.\n\nWhy: ' || v_why
      || E'\n\nEverything else works as usual. If you think this is a mistake, you can appeal: tap the line at the top of Home.');
    insert into public.audit_log (actor_profile, action, target_profile, target_owner, details)
    values (v_bot, 'user.restrict', r.reported_author, public.owner_of(r.reported_author),
      jsonb_build_object('messages', false, 'comments', true, 'posts', true, 'days', 1, 'reason', v_why, 'before', null));
  end if;
  return case when p_action = 'dismiss' then 'dismissed' when v_limited then 'removed and limited' else 'removed' end;
end $$;

revoke all on function public.set_bot_staff(uuid, boolean), public.bot_staff_reports(text), public.bot_staff_answer(text, bigint, text, text),
  porch_private.staff_bot(text), porch_private.for_staff_bot(public.reports, uuid) from public, anon, authenticated;
grant execute on function public.set_bot_staff(uuid, boolean) to authenticated;
-- the key inside decides, like for every bot function
grant execute on function public.bot_staff_reports(text), public.bot_staff_answer(text, bigint, text, text) to anon, authenticated;

notify pgrst, 'reload schema';
commit;
