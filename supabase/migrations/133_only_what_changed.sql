-- 133: less traffic. The chats list is asked for after every message, and each time all of it was sent.
--  * my_chats_since(p_have): the app says which chats it has and the mark each came with; only the ones
--    that differ now are sent (with their new marks), and the ids of those that left the list.
--    The rows are exactly those of my_chats(), so the privacy rules are the same.
--  * incoming_requests(): how many friend requests wait for you, without sending the whole friends list.
-- Older apps go on using my_chats() and friend_lists(). Safe to run again.
begin;
create or replace function public.my_chats_since(p_have jsonb default '{}')
returns jsonb language sql stable security definer set search_path = public, pg_temp as $$
  with have as materialized (
    select key as id, value as mark from jsonb_each_text(case when jsonb_typeof(p_have) = 'object' then p_have else '{}'::jsonb end)
  ), list as materialized (
    select c.id::text as id, to_jsonb(c) as chat, left(md5(to_jsonb(c)::text), 12) as mark from public.my_chats() c
  ), news as (
    select l.* from list l where not exists (select from have h where h.id = l.id and h.mark = l.mark)
  )
  select jsonb_build_object(
    'rows', coalesce((select jsonb_agg(chat) from news), '[]'::jsonb),
    'marks', coalesce((select jsonb_object_agg(id, mark) from news), '{}'::jsonb),
    'gone', coalesce((select jsonb_agg(h.id) from have h where not exists (select from list l where l.id = h.id)), '[]'::jsonb))
$$;
revoke all on function public.my_chats_since(jsonb) from public, anon;
grant execute on function public.my_chats_since(jsonb) to authenticated;

create or replace function public.incoming_requests()
returns int language sql stable security definer set search_path = public, pg_temp as $$
  select count(*)::int from public.friend_lists() where relation = 'incoming'
$$;
revoke all on function public.incoming_requests() from public, anon;
grant execute on function public.incoming_requests() to authenticated;
commit;
notify pgrst, 'reload schema';
