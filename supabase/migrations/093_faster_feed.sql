-- 093: a faster Home. For every post it might show, the feed asked "which profile is this person using?"
-- and "may this person see reports?" again. Both are the same for the whole page, so they are now worked
-- out once. Who can see what does not change: the same check, can_see_post_as, still decides each post.
-- Changes the live function in place, so nothing else in it can differ. Safe to run more than once.
do $$
declare
  v_def text := pg_get_functiondef('public.feed_posts(text,timestamptz,integer,uuid,uuid,bigint,integer)'::regprocedure);
  v_new text;
begin
  if position('reports_ok as materialized' in v_def) > 0 then return; end if;
  v_new := replace(v_def, 'staff as materialized (select public.is_admin() as admin),',
    'staff as materialized (select public.is_admin() as admin),
  -- (093) once, not once per post
  reports_ok as materialized (select public.has_perm(''reports.view'') as yes),');
  v_new := replace(v_new, 'public.can_see_post(po.id)',
    '(public.can_see_post_as((select id from me), po.id)
            or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = po.id)))');
  v_new := replace(v_new, 'public.can_see_post(p.id)',
    '(public.can_see_post_as((select id from me), p.id)
            or ((select yes from reports_ok) and exists (select 1 from public.reports r where r.post_id = p.id)))');
  if position('reports_ok as materialized' in v_new) = 0 or position('can_see_post(' in v_new) > 0 then
    raise exception 'feed_posts is not the version update 093 expects; nothing was changed';
  end if;
  execute v_new;
end $$;
