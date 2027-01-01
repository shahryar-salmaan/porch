-- 143: a list of your recent calls, and calls in the owner's numbers. Safe to run twice.
-- Everything comes from the lines calls leave in the chats (messages.call); the rows in `calls` are deleted after a day.
begin;

create index if not exists messages_calls on public.messages (chat_id, id desc) where call is not null;

-- Your calls, newest first. Runs with your own rights, so the privacy rules of messages count here too
-- (also in "See as them": a chat's calls show only after its opening was logged).
create or replace function public.recent_calls(p_before bigint default null)
returns table (id bigint, chat_id uuid, at timestamptz, mine boolean, answered boolean, seconds int,
               person_id uuid, username text, display_name text, avatar_url text, verified text)
language sql stable security invoker set search_path = public, pg_temp as $$
  -- first the 40 calls, then each person once: the privacy rules run for every row read
  with mine as materialized (
    select cm.chat_id, cm.profile_id, cm.cleared_id from public.chat_members cm where cm.profile_id = (select public.me())
  ), m as materialized (
    select x.id, x.chat_id, x.created_at, x.sender_id = mine.profile_id as mine, x.call from mine
     cross join lateral (select y.id, y.chat_id, y.created_at, y.sender_id, y.call from public.messages y
                          where y.chat_id = mine.chat_id and y.call is not null and y.deleted_at is null and y.id > mine.cleared_id
                            and (p_before is null or y.id < p_before) order by y.id desc limit 40) x
     order by x.id desc limit 40
  ), who as materialized (
    select d.chat_id, p.* from (select distinct m.chat_id from m) d
     cross join lateral (select o.profile_id from public.chat_members o where o.chat_id = d.chat_id and o.profile_id <> (select public.me()) limit 1) o
     cross join lateral (select q.id as person_id, q.username, q.display_name, q.avatar_url, q.verified::text as verified from public.profiles q where q.id = o.profile_id) p
  )
  select m.id, m.chat_id, m.created_at, m.mine, m.call->>'result' = 'answered', (m.call->>'seconds')::int,
         w.person_id, w.username, w.display_name, w.avatar_url, w.verified
    from m join who w on w.chat_id = m.chat_id order by m.id desc;
$$;
revoke all on function public.recent_calls(bigint) from public, anon;
grant execute on function public.recent_calls(bigint) to authenticated;

-- Who talks the most: numbers only, never with whom. (With whom is in one person's investigation, with a reason.)
create or replace function public.owner_top_callers(p_days int default 7)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, seconds bigint, calls bigint, started bigint)
language plpgsql stable security definer set search_path = public, pg_temp as $$
#variable_conflict use_column
declare v_from timestamptz := now() - make_interval(days => least(greatest(coalesce(p_days, 7), 1), 30));
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  return query
    select p.id, p.username, p.display_name, p.avatar_url, p.verified::text,
           coalesce(sum((m.call->>'seconds')::int), 0)::bigint, count(*) filter (where m.call->>'result' = 'answered'), count(*) filter (where m.sender_id = p.id)
      from public.messages m
      join public.chat_members cm on cm.chat_id = m.chat_id
      join public.profiles p on p.id = cm.profile_id and not p.is_bot
     where m.call is not null and m.created_at > v_from
       and (m.call->>'result' = 'answered' or m.sender_id = p.id)   -- a call nobody answered counts for the caller alone
     group by p.id order by 6 desc, 8 desc, p.username limit 20;
end;
$$;
revoke all on function public.owner_top_callers(int) from public, anon;
grant execute on function public.owner_top_callers(int) to authenticated;

-- The investigation also says who someone calls with most.
create or replace function public.owner_account_activity(p_profile uuid, p_reason text)
returns json language plpgsql security definer set search_path = public, auth as $$
declare
  v_owner uuid := public.owner_of(p_profile);
  v_ids uuid[];
begin
  perform porch_private.require_owner_investigation(p_reason);
  if v_owner is null then raise exception 'not_found'; end if;
  perform public.audit('account.investigate_activity', p_profile, jsonb_build_object('reason', left(trim(p_reason), 500)));
  select array_agg(profile_id) into v_ids from public.profile_owners where owner_id = v_owner;
  return json_build_object(
    'account_created_at', (select created_at from auth.users where id = v_owner),
    'last_sign_in_at',    (select last_sign_in_at from auth.users where id = v_owner),
    'email',              (select email from auth.users where id = v_owner),
    'profiles', (select coalesce(json_agg(json_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name,
                                                            'is_main', po.is_main) order by po.is_main desc, p.username), '[]')
                   from public.profile_owners po join public.profiles p on p.id = po.profile_id where po.owner_id = v_owner),
    'messages_1d',  (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '1 day'),
    'messages_7d',  (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '7 days'),
    'messages_30d', (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '30 days'),
    'posts_30d',    (select count(*) from public.posts where author_id = any(v_ids) and created_at > now() - interval '30 days'),
    'comments_30d', (select count(*) from public.comments where author_id = any(v_ids) and created_at > now() - interval '30 days'),
    'friends',      (select count(*) from public.friendships where status = 'accepted' and (requester = any(v_ids) or addressee = any(v_ids))),
    'friend_requests_7d', (select count(*) from public.friendships where requester = any(v_ids) and created_at > now() - interval '7 days'),
    'chats',        (select count(distinct chat_id) from public.chat_members where profile_id = any(v_ids)),
    'reports_about', (select count(*) from public.reports where reported_author = any(v_ids)),
    'reports_made',  (select count(*) from public.reports where reporter = any(v_ids)),
    -- who they chat with most in the last 30 days (one-to-one): what they sent, and what came back
    'top_contacts', (select coalesce(json_agg(t order by t.sent desc, t.username), '[]') from (
        select other.id, other.username, other.display_name, other.avatar_url, other.verified::text as verified, sum(s.n)::bigint as sent, max(s.last) as last_at,
               (select count(*) from public.messages b where b.sender_id = other.id and b.created_at > now() - interval '30 days'
                   and b.chat_id = any(array_agg(s.chat_id))) as got
          from (select m.chat_id, count(*) as n, max(m.created_at) as last from public.messages m
                 where m.sender_id = any(v_ids) and m.created_at > now() - interval '30 days' and m.kind <> 'system' group by m.chat_id) s
          join public.chats c on c.id = s.chat_id and c.kind = 'direct'
          join public.chat_members cm on cm.chat_id = c.id and not (cm.profile_id = any(v_ids))
          join public.profiles other on other.id = cm.profile_id
         group by other.id
         order by sum(s.n) desc limit 10) t),
    -- who they talk with most on calls, in the last 30 days: the lines the calls left in the chats
    'top_calls', (select coalesce(json_agg(t order by t.seconds desc, t.calls desc, t.username), '[]') from (
        select other.id, other.username, other.display_name, other.avatar_url, other.verified::text as verified,
               count(*) filter (where m.call->>'result' = 'answered') as calls,
               count(*) filter (where m.call->>'result' <> 'answered') as missed,
               coalesce(sum((m.call->>'seconds')::int), 0)::int as seconds, max(m.created_at) as last_at
          from public.messages m
          join public.chat_members cm on cm.chat_id = m.chat_id and not (cm.profile_id = any(v_ids))
          join public.profiles other on other.id = cm.profile_id
         where m.call is not null and m.created_at > now() - interval '30 days'
           and m.chat_id in (select chat_id from public.chat_members where profile_id = any(v_ids))
         group by other.id order by coalesce(sum((m.call->>'seconds')::int), 0) desc, count(*) desc limit 10) t),
    'top_groups', (select coalesce(json_agg(t order by t.sent desc, t.id), '[]') from (
        select c.id, coalesce(nullif(c.name, ''), 'Group') as name, count(*) as sent, max(m.created_at) as last_at,
               (select count(*) from public.chat_members x where x.chat_id = c.id) as members
          from public.messages m join public.chats c on c.id = m.chat_id and c.kind = 'group'
         where m.sender_id = any(v_ids) and m.created_at > now() - interval '30 days' and m.kind <> 'system'
         group by c.id order by count(*) desc limit 5) t),
    -- messages a day for the last 14 days
    'messages_by_day', (select coalesce(json_agg(json_build_object('day', d::date, 'n',
          (select count(*) from public.messages where sender_id = any(v_ids) and created_at >= d and created_at < d + interval '1 day')) order by d), '[]')
        from generate_series(date_trunc('day', now()) - interval '13 days', date_trunc('day', now()), interval '1 day') d)
  );
end;
$$;
revoke all on function public.owner_account_activity(uuid, text) from public, anon;
grant execute on function public.owner_account_activity(uuid, text) to authenticated;
commit;
notify pgrst, 'reload schema';
