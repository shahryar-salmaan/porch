begin;
-- 170: One snapshot for the profile switcher. No viewer ID from the client
-- determines access. RLS and column privileges apply as the signed-in caller.
set local lock_timeout = '1s';
create or replace function public.my_profile_bundle(p_account uuid)
returns jsonb language sql stable security invoker
set search_path = public, pg_temp as $body$
  select jsonb_build_object(
    'owned', coalesce((
      select jsonb_agg(jsonb_build_object('is_main',o.is_main,'profile',to_jsonb(p)))
      from public.profile_owners o left join public.profiles p on p.id=o.profile_id
      where o.owner_id=a.id
    ), '[]'::jsonb),
    'pages', coalesce((
      select jsonb_agg(jsonb_build_object('role',pa.role,'page',to_jsonb(p)))
      from public.page_admins pa left join public.profiles p on p.id=pa.page_id
      where pa.owner_id=a.id
    ), '[]'::jsonb),
    'active', (select s.active_profile from public.account_settings s where s.owner_id=a.id)
  )
  from (select auth.uid() as id) a
  where a.id=p_account and coalesce(current_setting('porch.view_as',true),'')='';
$body$;
revoke all on function public.my_profile_bundle(uuid) from public, anon;
grant execute on function public.my_profile_bundle(uuid) to authenticated;
commit;
