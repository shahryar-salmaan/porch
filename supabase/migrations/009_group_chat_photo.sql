-- 009: group chats can have a photo.
-- Safe to run more than once.
--
-- Only a group's admins can change its photo (like renaming the group). The photo
-- must be one the admin uploaded to their own folder in the "photos" bucket, so
-- nobody can point a group at a file from somewhere else. An empty value removes it.

create or replace function public.set_group_photo(p_chat uuid, p_url text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_me  uuid := public.me();
  v_url text := nullif(trim(coalesce(p_url, '')), '');
begin
  if public.is_banned() then raise exception 'not_allowed'; end if;
  if not public.is_group_admin(p_chat) then raise exception 'not_group_admin'; end if;
  if v_url is not null and (
       v_url !~ '^https://'
       or position('/storage/v1/object/public/photos/' || v_me::text || '/' in v_url) = 0
       or char_length(v_url) > 500
     ) then
    raise exception 'bad_photo';
  end if;
  update public.chats set avatar_url = v_url
   where id = p_chat and kind = 'group' and avatar_url is distinct from v_url;
  if not found then return; end if;
  perform public.chat_event(p_chat, v_me,
    case when v_url is null then public.pname(v_me) || ' removed the group photo'
         else public.pname(v_me) || ' changed the group photo' end);
end;
$$;

revoke execute on function public.set_group_photo(uuid, text) from public, anon;
grant execute on function public.set_group_photo(uuid, text) to authenticated;
