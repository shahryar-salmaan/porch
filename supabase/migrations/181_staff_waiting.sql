-- 181: what waits for this staff member, for the small numbers on Admin, its tiles and its tabs. Only totals, and only of what
-- they may handle: appeals they can answer themselves, problems nobody has looked at yet. Everyone else gets nothing.
-- One small question for the whole page. Safe to run again.
begin;
create or replace function public.staff_waiting()
returns jsonb language plpgsql stable security definer set search_path = '' as $$
begin
  if public.is_banned() or public.staff_role() is null then return '{}'::jsonb; end if;
  return jsonb_build_object(
    'reports', case when public.has_perm('reports.view') then (select count(*) from public.reports r where not r.resolved) else 0 end,
    'appeals', (select count(*) from public.appeals a where a.status = 'open' and porch_private.may_answer_appeal(a.kind) and a.owner_id <> auth.uid()
      and (public.staff_role() = 'owner' or a.by_owner_id is distinct from auth.uid()
        and public.staff_rank((select s.role from public.staff_roles s where s.owner_id = a.owner_id)) < public.staff_rank(public.staff_role()))),
    'verification', case when public.has_perm('verification.review') then (select count(*) from public.verification_requests v where v.status = 'pending') else 0 end,
    'bots', public.bots_waiting(),
    'problems', case when public.has_perm('problems.handle') then (select count(*) from public.problem_reports p where p.status = 'new') else 0 end);
end $$;
revoke all on function public.staff_waiting() from public, anon;
grant execute on function public.staff_waiting() to authenticated;
notify pgrst, 'reload schema';
commit;
