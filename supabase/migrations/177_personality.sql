-- 177: the personality test. Only the result is kept ("INFP-62-75-81-56": the type, and how far someone leans to each
-- letter), never the answers. It has its own "who can see this", written only by save_personality, so saving Edit profile
-- in an older app never changes it. It isn't on the public page and in no totals. Only adds. Safe to run more than once.
begin;

alter table public.profile_details add column if not exists personality text not null default '';
alter table public.profile_details add column if not exists personality_for text not null default 'friends';
alter table public.profile_details drop constraint if exists profile_details_personality_check;
alter table public.profile_details add constraint profile_details_personality_check check (
  personality = '' or personality ~ '^[EI][SN][TF][JP](-([5-9][0-9]|100)){4}$');
alter table public.profile_details drop constraint if exists profile_details_personality_for_check;
alter table public.profile_details add constraint profile_details_personality_for_check check (personality_for in ('everyone', 'friends', 'only_me'));

create function pg_temp.fn(p regprocedure) returns text language sql as $$ select replace(pg_get_functiondef(p), chr(13), '') $$;
create function pg_temp.swap(d text, a text, b text) returns text language plpgsql as $$
begin
  if position(a in d) = 0 then raise exception 'migration 177: not found: %', left(a, 60); end if;
  return replace(d, a, b);
end $$;

do $$
declare d text;
begin
  d := pg_temp.fn('public.profile_about(uuid)');
  if d not like '%personality%' then
    d := pg_temp.swap(d, 'field_visibility jsonb, gender text)', 'field_visibility jsonb, gender text, personality text, personality_for text)');
    d := pg_temp.swap(d, ' as see_gender', ' as see_gender,
           (d.full or (d.reach and public.about_allows(d.personality_for, d.friends))) as see_personality');
    d := pg_temp.swap(d, 'case when s.see_gender then s.gender else '''' end', 'case when s.see_gender then s.gender else '''' end,
         case when s.see_personality then s.personality else '''' end, case when s.full then s.personality_for end');
    drop function public.profile_about(uuid);
    execute d;
  end if;
  -- "View as": the same rule
  d := pg_temp.fn('public.profile_preview(text,uuid)');
  if d not like '%personality%' then
    execute pg_temp.swap(d, '''gender'', case when', '''personality_for'', null, ''personality'', case when public.about_allows(d.personality_for, fr) then d.personality else '''' end, ''gender'', case when');
  end if;
end $$;
revoke all on function public.profile_about(uuid) from public, anon;
grant execute on function public.profile_about(uuid) to authenticated;
revoke all on function public.profile_preview(text, uuid) from public, anon;
grant execute on function public.profile_preview(text, uuid) to authenticated;

-- Saves your result, or with '' takes it away.
create or replace function public.save_personality(p_result text, p_for text default 'friends')
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := public.me();
begin
  if v is null or public.is_banned() or exists (select 1 from public.profiles where id = v and (is_page or is_bot)) then raise exception 'not allowed'; end if;
  insert into public.profile_details (profile_id, personality, personality_for) values (v, coalesce(p_result, ''), coalesce(p_for, 'friends'))
  on conflict (profile_id) do update set personality = excluded.personality, personality_for = excluded.personality_for;
end $$;
revoke all on function public.save_personality(text, text) from public, anon;
grant execute on function public.save_personality(text, text) to authenticated;

notify pgrst, 'reload schema';
commit;
