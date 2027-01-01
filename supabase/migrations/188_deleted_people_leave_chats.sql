-- 188: when somebody deletes their profile, their name really goes from their old messages. Safe to re-run.
-- messages.sender_id, reply_to and story_id empty themselves when what they point to is deleted (on delete set null), but
-- two older rules put the old sender and quote back ("only the text may change"). So a deleted profile's number stayed
-- on its messages, and deleting a profile that had voted in a poll of its own failed altogether.
-- Still nobody can take their name off a message: it goes only when the profile, or the quoted message, no longer exists.
begin;

/** The message with what was deleted taken out: nothing else of it changes. */
create or replace function porch_private.without_gone(new_row public.messages, old_row public.messages)
returns public.messages language plpgsql stable security definer set search_path = '' as $$
declare r public.messages := old_row;
begin
  if new_row.sender_id is null and old_row.sender_id is not null and not exists (select 1 from public.profiles where id = old_row.sender_id) then r.sender_id := null; end if;
  if new_row.reply_to is null and old_row.reply_to is not null and not exists (select 1 from public.messages where id = old_row.reply_to) then r.reply_to := null; end if;
  if new_row.story_id is null and old_row.story_id is not null and not exists (select 1 from public.stories where id = old_row.story_id) then r.story_id := null; end if;
  return r;
end $$;
revoke all on function porch_private.without_gone(public.messages, public.messages) from public, anon, authenticated;

do $$
declare d text; n text;
begin
  d := replace(pg_get_functiondef('public.messages_before_write()'::regprocedure), chr(13), '');
  if d not like '%without_gone%' then
    n := replace(d, 'if old.deleted_at is not null then', '-- only the database itself empties these (people''s own changes come in as authenticated)
    if current_user not in (''authenticated'', ''anon'') then old := porch_private.without_gone(new, old); end if;
    if old.deleted_at is not null then');
    if n = d then raise exception 'migration 188: messages_before_write looks different'; end if;
    execute n;
  end if;
  d := replace(pg_get_functiondef('public.messages_guard()'::regprocedure), chr(13), '');
  if d not like '%without_gone%' then
    n := replace(d, 'if old.kind = ''system'' then return old; end if;', 'if old.kind = ''system'' then
      if current_user in (''authenticated'', ''anon'') then return old; end if;
      return porch_private.without_gone(new, old);
    end if;');
    if n = d then raise exception 'migration 188: messages_guard looks different'; end if;
    execute n;
  end if;
end $$;
revoke all on function public.messages_guard(), public.messages_before_write() from public, anon, authenticated;
commit;
