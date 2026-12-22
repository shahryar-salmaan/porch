-- 058: faster @mention suggestions.
-- The old version ran several small lookups for every profile on Porch on each key press
-- (the profiles read rule, "are we friends", "did I block them", and "who am I" again and
-- again), so it got slower as Porch grew. This one works out who you are once, starts from the
-- chat's members inside a chat, and applies the same rules with plain joins.
-- Same name, inputs and results, so the website and the app need no change. Safe to run more than once.

create or replace function public.mention_suggestions(p_query text, p_chat uuid default null, p_limit int default 8)
returns table (id uuid, username text, display_name text, avatar_url text, verified text, is_friend boolean)
language plpgsql stable security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_q text := lower(replace(replace(replace(coalesce(p_query, ''), '\', ''), '%', ''), '_', '\_'));
  v_limit int := least(greatest(coalesce(p_limit, 8), 1), 20);
begin
  if v_me is null then return; end if;
  -- In a chat: only its members, and only if you are in it.
  if p_chat is not null and not exists (select 1 from public.chat_members m where m.chat_id = p_chat and public.owns(m.profile_id)) then
    return;
  end if;

  return query
  with friends as (
    select case when f.requester = v_me then f.addressee else f.requester end as fid
      from public.friendships f
     where f.status = 'accepted' and (f.requester = v_me or f.addressee = v_me)
  ),
  pool as (
    select p.id, p.username, p.display_name, p.avatar_url, p.verified
      from public.profiles p
     where p_chat is null
       and (p.username like v_q || '%' or lower(p.display_name) like v_q || '%')
    union all
    select p.id, p.username, p.display_name, p.avatar_url, p.verified
      from public.chat_members m join public.profiles p on p.id = m.profile_id
     where p_chat is not null and m.chat_id = p_chat
       and (p.username like v_q || '%' or lower(p.display_name) like v_q || '%')
  )
  select c.id, c.username, c.display_name, c.avatar_url, c.verified, (fr.fid is not null)
    from pool c
    left join friends fr on fr.fid = c.id
   where c.id <> v_me
     -- the same rule as before: never people you blocked or who blocked you
     and not exists (select 1 from public.blocks b
                      where (b.blocker = v_me and b.blocked = c.id) or (b.blocker = c.id and b.blocked = v_me))
   order by (fr.fid is not null) desc, c.username = v_q desc, c.username
   limit v_limit;
end;
$$;
revoke execute on function public.mention_suggestions(text, uuid, int) from public, anon;
grant execute on function public.mention_suggestions(text, uuid, int) to authenticated;
