-- Porch 162: a username nobody can take (the owner's list, 155) no longer leads to who had it before:
-- "@username" in a sentence is only a word. Every other old username leads on as in 159. Safe to run more than once.
begin;

create or replace function public.people_by_username(p_names text[])
returns table (asked text, username text, display_name text)
language sql stable security definer set search_path = '' as $$
  select a.name, p.username, p.display_name
    from (select distinct lower(n) as name from unnest(p_names[1:60]) n) a
    join lateral (
      select q.* from public.profiles q where q.username = a.name
      union all
      select q.* from porch_private.old_usernames o join public.profiles q on q.id = o.profile_id
       where o.username = a.name and not exists (select 1 from public.profiles z where z.username = a.name)
         and not exists (select 1 from porch_private.reserved_words r where r.word = o.username)   -- the exact word only
      limit 1) p on true
   where auth.uid() is not null and (public.owns(p.id) or not public.has_blocked(p.id, public.me()));
$$;
revoke all on function public.people_by_username(text[]) from public, anon;
grant execute on function public.people_by_username(text[]) to authenticated;
notify pgrst, 'reload schema';

commit;
