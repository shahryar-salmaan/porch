-- Substitute predictable inbox rows only inside a rolled-back test transaction.
begin;
create or replace function public.my_chats()
 RETURNS TABLE(id uuid, kind text, name text, avatar_url text, last_message_at timestamp with time zone, other_id uuid, other_username text, other_name text, other_avatar text, other_is_bot boolean, other_verified text, last_body text, last_sender uuid, last_has_image boolean, unread bigint, member_count bigint, muted_until timestamp with time zone, other_nickname text, cleared_id bigint, last_kind text, last_has_audio boolean, last_read_id bigint, request_state text, last_seen boolean, last_gif boolean, last_sticker boolean, last_sender_name text)
language sql stable security definer set search_path to 'public' as $$
  select '00000000-0000-0000-0000-000000000001'::uuid,
         null::text,
         'দুই'::text,
         null::text,
         null::timestamp with time zone,
         null::uuid,
         null::text,
         null::text,
         null::text,
         null::boolean,
         null::text,
         null::text,
         null::uuid,
         null::boolean,
         3::bigint,
         null::bigint,
         null::timestamp with time zone,
         null::text,
         null::bigint,
         null::text,
         null::boolean,
         null::bigint,
         null::text,
         null::boolean,
         null::boolean,
         null::boolean,
         null::text;
$$;
do $$
declare
  initial jsonb := public.my_chats_since();
  expected jsonb := (select to_jsonb(c) from public.my_chats() c);
  marks jsonb := jsonb_build_object(expected->>'id', left(md5(expected::text),12));
begin
  if initial is distinct from jsonb_build_object('rows', jsonb_build_array(expected), 'marks', marks, 'gone', '[]'::jsonb)
     or public.my_chats_since('[]') is distinct from initial
     or public.my_chats_since(null) is distinct from initial
     or public.my_chats_since(jsonb_build_object(expected->>'id','old')) is distinct from initial
     or public.my_chats_since(marks || '{"removed":"old"}'::jsonb) is distinct from '{"rows":[],"marks":{},"gone":["removed"]}'::jsonb then
    raise exception 'Chat sync response changed';
  end if;
end $$;
rollback;