-- Porch 158: badges to collect. Safe to run more than once.
-- Some are given by hand (honorary), some by Porch itself when somebody gets there. Nobody can give the automatic ones by hand,
-- Founder included. By hand only the owner gives them now (the owner's wish); the power badges.manage can still be given to one person.
-- Badges are given, not chased: the apps never list the ones somebody doesn't have, and the words here say no numbers.
begin;

insert into public.badges (key, name, description, icon, automatic) values
  ('helping_hand', 'Helping hand', 'Helps other people on Porch', 'heart', false),
  ('photographer', 'Photographer', 'Shares photos worth stopping for', 'camera', false),
  ('writer', 'Writer', 'Has a way with words', 'pen', false),
  ('musician', 'Musician', 'Makes music', 'music', false),
  ('coder', 'Coder', 'Helped build something for Porch', 'code', false),
  ('bright_idea', 'Bright idea', 'Suggested something that is now in Porch', 'zap', false),
  ('champion', 'Champion', 'Won a Porch event', 'laurel', false),
  ('community_star', 'Community star', 'Makes Porch a kinder place', 'star', false),
  ('rare_gem', 'Rare gem', 'Given very rarely', 'gem', false),
  ('one_month', 'One month', 'On Porch for a month', 'moon', true),
  ('one_year', 'One year', 'On Porch for a whole year', 'cake', true),
  ('well_liked', 'Well liked', 'Many different people liked their posts', 'flame', true),
  ('going_places', 'Going places', 'Many people follow them', 'rocket', true),
  ('good_talk', 'Good talk', 'Their posts get many people talking', 'hash', true),
  ('game_master', 'Game master', 'Won games against many different people', 'gamepad', true)
on conflict (key) do nothing;

do $$
declare d text; n text; a text; r text;
begin
  -- the owner alone, unless they give one person the power
  d := replace(pg_get_functiondef('public.role_permissions(text)'::regprocedure), chr(13), '');
  foreach r in array array['admin', 'verifier', 'community'] loop
    n := regexp_replace(d, '(when ''' || r || ''' then array\[[^\]]*?), ''badges\.manage''', '\1');
    d := n;
  end loop;
  if (length(d) - length(replace(d, 'badges.manage', ''))) / length('badges.manage') <> 1 then raise exception 'migration 158: role_permissions looks different'; end if;
  execute d;

  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if d not like '%badges.likers%' then
    a := '    (''names.username_min''';
    if position(a in d) = 0 then raise exception 'migration 158: rule_catalog looks different'; end if;
    execute replace(d, a, '    (''badges.likers'',             ''Badges'',       ''Well liked: people who liked their posts'', ''Porch gives these once a day by itself, and nobody loses one again. 0 = not given.'', 50, 0, 100000),
    (''badges.followers'',          ''Badges'',       ''Going places: followers'',          ''0 = not given.'', 100, 0, 1000000),
    (''badges.talkers'',            ''Badges'',       ''Good talk: people who commented on their posts'', ''0 = not given.'', 30, 0, 100000),
    (''badges.wins'',               ''Badges'',       ''Game master: different people beaten in games'', ''0 = not given.'', 10, 0, 10000),
' || a);
  end if;
end $$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

/** The person hears once that a badge is theirs. */
create or replace function porch_private.tell_badge(p_profile uuid, p_key text)
returns void language plpgsql security definer set search_path = '' as $$
declare b record; t text;
begin
  select name, description into b from public.badges where key = p_key;
  t := 'You got a badge: ' || b.name;
  if exists (select 1 from public.notices where profile_id = p_profile and title = left(t, 120)) then return; end if;
  perform public.give_notice(p_profile, 'message', t,
    case when b.description = '' then '' else rtrim(b.description, '.') || '. ' end || 'It''s in the collection on your profile now. You choose there which badges show.');
end;
$$;

create or replace function public.give_badge(p_profile uuid, p_key text, p_give boolean)
returns void language plpgsql security definer set search_path = 'public' as $$
begin
  if not public.has_perm('badges.manage') then raise exception 'not_allowed'; end if;
  if exists (select 1 from public.badges where key = p_key and automatic) then raise exception 'automatic_badge'; end if;
  if p_give then
    insert into public.badge_awards (profile_id, badge_key, given_by) values (p_profile, p_key, public.me()) on conflict do nothing;
    if found and not public.owns(p_profile) then perform porch_private.tell_badge(p_profile, p_key); end if;
  else
    delete from public.badge_awards where profile_id = p_profile and badge_key = p_key;
  end if;
  perform public.audit(case when p_give then 'badge.give' else 'badge.take' end, p_profile, jsonb_build_object('key', p_key));
end;
$$;

/** Once a day: who got there since yesterday. Your own other profiles, bots and pages never count, and bots and pages get none. */
create or replace function porch_private.give_automatic_badges()
returns integer language plpgsql security definer set search_path = '' as $$
declare v record; n integer := 0;
begin
  for v in
    with people as (
      select p.id, p.created_at, o.owner_id from public.profiles p join public.profile_owners o on o.profile_id = p.id
       where not p.is_bot and not p.is_page
    ), got as (
      select id, 'one_month' as key from people where created_at < now() - interval '1 month'
      union all select id, 'one_year' from people where created_at < now() - interval '1 year'
      union all select a.id, 'well_liked' from public.likes l join public.posts p on p.id = l.post_id
          join people a on a.id = p.author_id join people b on b.id = l.user_id and b.owner_id <> a.owner_id
        where public.rule('badges.likers') > 0 group by a.id having count(distinct b.owner_id) >= public.rule('badges.likers')
      union all select a.id, 'going_places' from public.follows f
          join people a on a.id = f.followee join people b on b.id = f.follower and b.owner_id <> a.owner_id
        where f.status = 'accepted' and public.rule('badges.followers') > 0 group by a.id having count(distinct b.owner_id) >= public.rule('badges.followers')
      union all select a.id, 'good_talk' from public.comments c join public.posts p on p.id = c.post_id
          join people a on a.id = p.author_id join people b on b.id = c.author_id and b.owner_id <> a.owner_id
        where public.rule('badges.talkers') > 0 group by a.id having count(distinct b.owner_id) >= public.rule('badges.talkers')
      union all select a.id, 'game_master' from (
          select winner, case when winner = x_id then o_id else x_id end as loser from public.game_matches where winner is not null
          union all select g.winner, u from public.ludo_games g cross join unnest(g.players) u where g.winner is not null and u <> g.winner) w
          join people a on a.id = w.winner join people b on b.id = w.loser and b.owner_id <> a.owner_id
        where public.rule('badges.wins') > 0 group by a.id having count(distinct b.owner_id) >= public.rule('badges.wins')
    )
    insert into public.badge_awards (profile_id, badge_key)
    select g.id, g.key from got g join public.badges b on b.key = g.key
    on conflict do nothing returning profile_id, badge_key
  loop
    n := n + 1;
    perform porch_private.tell_badge(v.profile_id, v.badge_key);
  end loop;
  return n;
end;
$$;
revoke all on function porch_private.tell_badge(uuid, text), porch_private.give_automatic_badges() from public, anon, authenticated;
revoke all on function public.give_badge(uuid, text, boolean) from public, anon;
grant execute on function public.give_badge(uuid, text, boolean) to authenticated;

-- in the evening in Bangladesh, because the person gets a notification
do $$
begin
  if exists (select 1 from pg_extension where extname = 'pg_cron') then
    perform cron.schedule('porch-badges', '10 13 * * *', 'select porch_private.give_automatic_badges()');
  end if;
end $$;
notify pgrst, 'reload schema';

commit;
