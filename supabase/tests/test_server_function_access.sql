-- 081: the server functions can read and write exactly what they need.
\set ON_ERROR_STOP on
begin;
select test.ok(has_column_privilege('service_role', 'public.likes', 'kind', 'select')
  and has_column_privilege('service_role', 'public.likes', 'post_id', 'select')
  and has_column_privilege('service_role', 'public.likes', 'user_id', 'select'), 'push can read which reaction it was');
select test.ok(not has_table_privilege('service_role', 'public.likes', 'insert')
  and not has_table_privilege('service_role', 'public.likes', 'delete'), 'push cannot change reactions');
select test.ok(has_table_privilege('service_role', 'public.link_previews', 'select')
  and has_table_privilege('service_role', 'public.link_previews', 'insert')
  and has_table_privilege('service_role', 'public.link_previews', 'update'), 'link-preview can keep its copy');
select test.ok(not has_table_privilege('authenticated', 'public.link_previews', 'insert'), 'people still cannot write previews');
rollback;
