-- 207: the owner's staff bot knows the team (the owner's wish, 2 Jan 2027, for Lily: who does what job, how much they do, and
-- helping staff when the owner is away). Only the bot the owner took into the staff (203). Numbers only: kinds of actions and
-- how often, what was undone, what waits. Never about whom an action was, its reason, or words of anybody. Only each person's
-- main profile, so their other ones stay unknown. The bot itself must tell these numbers to the owner alone. Safe to re-run.
begin;
create or replace function public.bot_staff_team(p_key text, p_days int default 7)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := porch_private.staff_bot(p_key); v_days int := least(greatest(coalesce(p_days, 7), 1), 90); v_from timestamptz := now() - make_interval(days => v_days);
begin
  perform porch_private.bot_slow(v_bot, 'team', 10);
  return jsonb_build_object('days', v_days,
    'team', (select coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('id', p.id, 'name', p.display_name, 'username', p.username, 'role', r.role, 'since', r.granted_at::date,
        'did', coalesce(l.total, 0), 'on_days', coalesce(l.days, 0), 'undone', nullif(l.undone, 0), 'last_did', l.last_at, 'actions', l.actions,
        'appeals_won_against', (select nullif(count(*), 0) from public.appeals a where a.by_owner_id = r.owner_id and a.status = 'accepted' and a.answered_at > v_from))) order by public.staff_rank(r.role) desc, p.display_name), '[]')
      from public.staff_roles r
      join lateral (select x.* from public.profile_owners o join public.profiles x on x.id = o.profile_id where o.owner_id = r.owner_id order by o.is_main desc limit 1) p on true
      left join lateral (select sum(g.n)::int as total, sum(g.u)::int as undone, max(g.last_at) as last_at, jsonb_object_agg(g.action, g.n) as actions,
           (select count(distinct (b.created_at at time zone 'Asia/Dhaka')::date) from public.audit_log b where b.actor_id = r.owner_id and b.created_at > v_from) as days
         from (select a.action, count(*) as n, count(a.undone_at) as u, max(a.created_at) as last_at from public.audit_log a where a.actor_id = r.owner_id and a.created_at > v_from group by a.action) g) l on true),
    'waiting', (select jsonb_build_object(
      'reports', (select count(*) from public.reports x where not x.resolved), 'oldest_report_hours', (select floor(extract(epoch from now() - min(x.created_at)) / 3600) from public.reports x where not x.resolved),
      'appeals', (select count(*) from public.appeals x where x.status = 'open'), 'oldest_appeal_hours', (select floor(extract(epoch from now() - min(x.created_at)) / 3600) from public.appeals x where x.status = 'open'),
      'verification', (select count(*) from public.verification_requests x where x.status = 'pending'), 'problem_reports', (select count(*) from public.problem_reports x where x.status = 'new'))));
end $$;
revoke all on function public.bot_staff_team(text, int) from public;
grant execute on function public.bot_staff_team(text, int) to anon, authenticated;
notify pgrst, 'reload schema';
commit;
