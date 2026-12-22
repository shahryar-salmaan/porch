\set ON_ERROR_STOP 1

do $$
begin
  if not exists (
    select 1
      from pg_index
     where indexrelid = to_regclass('public.messages_chat_newest_idx')
       and indisvalid and indisready
       and pg_get_indexdef(indexrelid) ~* '\(chat_id, id DESC NULLS LAST\)'
  ) then
    raise exception 'Missing valid index for newest-first PostgREST chat pages';
  end if;
  if to_regclass('public.messages_chat_idx') is null then
    raise exception 'Existing messages index must remain for other query orders';
  end if;
end;
$$;
