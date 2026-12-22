-- 073: limits only a bot could reach, and any limit can be turned off (0 = no limit).
-- The old limits (40 messages a minute since launch, 120 comments an hour...) stopped real people who
-- chat fast. The new defaults are far above what a person can type; they only stop scripts that flood
-- everyone. The owner can still change any of them in Admin -> Rules, or set 0 to turn one off.
-- Changed values are kept. Safe to run more than once.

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
    ('reports.per_hour',            'Everyone',     'Reports per hour',                  'Only stops scripts; 0 = no limit.', 100, 0, 1000)
$$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

create or replace function public.enforce_rate_limit()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_n int;
  v_lim int;
  v_age int := public.rule('new.age_hours');
  v_new boolean := false;
begin
  if auth.uid() is null then return new; end if;
  if v_age > 0 then
    v_new := coalesce((select u.created_at > now() - make_interval(hours => v_age) from auth.users u where u.id = auth.uid()), false);
  end if;
  -- 0 means no limit: then nothing is counted at all
  if tg_table_name = 'posts' then
    v_lim := public.rule(case when v_new then 'new.posts_per_hour' else 'posts.per_hour' end);
    if v_lim > 0 then
      select count(*) into v_n from public.posts
       where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids());
      if v_n >= v_lim then raise exception 'rate_limited' using hint = 'posts'; end if;
    end if;
  elsif tg_table_name = 'comments' then
    v_lim := public.rule(case when v_new then 'new.comments_per_hour' else 'comments.per_hour' end);
    if v_lim > 0 then
      select count(*) into v_n from public.comments
       where created_at > now() - interval '1 hour' and author_id in (select public.my_profile_ids());
      if v_n >= v_lim then raise exception 'rate_limited' using hint = 'comments'; end if;
    end if;
  elsif tg_table_name = 'messages' then
    v_lim := public.rule(case when v_new then 'new.messages_per_minute' else 'messages.per_minute' end);
    if v_lim > 0 then
      select count(*) into v_n from public.messages
       where created_at > now() - interval '1 minute' and sender_id in (select public.my_profile_ids());
      if v_n >= v_lim then raise exception 'rate_limited' using hint = 'messages'; end if;
    end if;
  elsif tg_table_name = 'friendships' then
    v_lim := public.rule(case when v_new then 'new.friend_requests_per_hour' else 'friend_requests.per_hour' end);
    if v_lim > 0 then
      select count(*) into v_n from public.friendships
       where created_at > now() - interval '1 hour' and requester in (select public.my_profile_ids());
      if v_n >= v_lim then raise exception 'rate_limited' using hint = 'friend requests'; end if;
    end if;
  elsif tg_table_name = 'follows' then
    v_lim := public.rule('follows.per_hour');
    if v_lim > 0 then
      select count(*) into v_n from public.follows
       where created_at > now() - interval '1 hour' and follower in (select public.my_profile_ids());
      if v_n >= v_lim then raise exception 'rate_limited' using hint = 'follows'; end if;
    end if;
  elsif tg_table_name = 'reports' then
    v_lim := public.rule('reports.per_hour');
    if v_lim > 0 then
      select count(*) into v_n from public.reports
       where created_at > now() - interval '1 hour' and reporter in (select public.my_profile_ids());
      if v_n >= v_lim then raise exception 'rate_limited' using hint = 'reports'; end if;
    end if;
  end if;
  return new;
end;
$$;
revoke execute on function public.enforce_rate_limit() from public, anon, authenticated;
