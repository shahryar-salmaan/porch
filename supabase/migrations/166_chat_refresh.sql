begin;
-- 166: Keep the same inbox permissions, row contents and 12-character marks.
set local lock_timeout = '1s';
CREATE OR REPLACE FUNCTION public.my_chats_since(p_have jsonb DEFAULT '{}'::jsonb)
 RETURNS jsonb
 LANGUAGE sql
 STABLE SECURITY DEFINER
 SET search_path TO 'public', 'pg_temp'
AS $function$
  with have as materialized (
    select key as id, value as mark from jsonb_each_text(case when jsonb_typeof(p_have) = 'object' then p_have else '{}'::jsonb end)
  ), encoded as materialized (
    -- Materialize before hashing so each inbox row is serialized just once.
    select c.id::text as id, to_jsonb(c) as chat from public.my_chats() c
  ), list as materialized (
    select id, chat, left(md5(chat::text), 12) as mark from encoded
  ), news as materialized (
    select l.* from list l where not exists (select from have h where h.id = l.id and h.mark = l.mark)
  )
  select jsonb_build_object(
    'rows', coalesce((select jsonb_agg(chat) from news), '[]'::jsonb),
    'marks', coalesce((select jsonb_object_agg(id, mark) from news), '{}'::jsonb),
    'gone', coalesce((select jsonb_agg(h.id) from have h where not exists (select from list l where l.id = h.id)), '[]'::jsonb))
$function$;
revoke all on function public.my_chats_since(jsonb) from public, anon;
grant execute on function public.my_chats_since(jsonb) to authenticated;
commit;
