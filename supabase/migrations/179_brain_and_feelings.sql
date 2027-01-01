-- 179: two more tests for the profile, like the personality test (177). Only the result is kept, never the answers:
-- brain "4-5-3-4": puzzles right out of five for patterns, numbers, shapes and logic; feelings "72-88-60-90-75": how strong
-- each of the five parts is. Each has its own "who can see this". Not on the public page, in no totals. Only adds.
-- Safe to run more than once.
begin;

alter table public.profile_details add column if not exists brain text not null default '';
alter table public.profile_details add column if not exists brain_for text not null default 'friends';
alter table public.profile_details add column if not exists feelings text not null default '';
alter table public.profile_details add column if not exists feelings_for text not null default 'friends';
alter table public.profile_details drop constraint if exists profile_details_brain_check;
alter table public.profile_details add constraint profile_details_brain_check check (brain = '' or brain ~ '^[0-5](-[0-5]){3}$');
alter table public.profile_details drop constraint if exists profile_details_feelings_check;
alter table public.profile_details add constraint profile_details_feelings_check check (feelings = '' or feelings ~ '^([0-9]|[1-9][0-9]|100)(-([0-9]|[1-9][0-9]|100)){4}$');
alter table public.profile_details drop constraint if exists profile_details_tests_for_check;
alter table public.profile_details add constraint profile_details_tests_for_check check (
  brain_for in ('everyone', 'friends', 'only_me') and feelings_for in ('everyone', 'friends', 'only_me'));

create function pg_temp.fn(p regprocedure) returns text language sql as $$ select replace(pg_get_functiondef(p), chr(13), '') $$;
create function pg_temp.swap(d text, a text, b text) returns text language plpgsql as $$
begin
  if position(a in d) = 0 then raise exception 'migration 179: not found: %', left(a, 60); end if;
  return replace(d, a, b);
end $$;

do $$
declare d text;
begin
  d := pg_temp.fn('public.profile_about(uuid)');
  if d not like '%feelings%' then
    d := pg_temp.swap(d, 'personality text, personality_for text)', 'personality text, personality_for text, brain text, brain_for text, feelings text, feelings_for text)');
    d := pg_temp.swap(d, ' as see_personality', ' as see_personality,
           (d.full or (d.reach and public.about_allows(d.brain_for, d.friends))) as see_brain,
           (d.full or (d.reach and public.about_allows(d.feelings_for, d.friends))) as see_feelings');
    d := pg_temp.swap(d, 'case when s.full then s.personality_for end', 'case when s.full then s.personality_for end,
         case when s.see_brain then s.brain else '''' end, case when s.full then s.brain_for end,
         case when s.see_feelings then s.feelings else '''' end, case when s.full then s.feelings_for end');
    drop function public.profile_about(uuid);
    execute d;
  end if;
  -- "View as": the same rule
  d := pg_temp.fn('public.profile_preview(text,uuid)');
  if d not like '%feelings%' then
    execute pg_temp.swap(d, '''personality_for'', null,', '''personality_for'', null, ''brain_for'', null, ''feelings_for'', null,
      ''brain'', case when public.about_allows(d.brain_for, fr) then d.brain else '''' end, ''feelings'', case when public.about_allows(d.feelings_for, fr) then d.feelings else '''' end,');
  end if;
end $$;
revoke all on function public.profile_about(uuid) from public, anon;
grant execute on function public.profile_about(uuid) to authenticated;
revoke all on function public.profile_preview(text, uuid) from public, anon;
grant execute on function public.profile_preview(text, uuid) to authenticated;

-- Saves the result of one test ('brain' or 'feelings'), or with '' takes it away.
create or replace function public.save_test(p_test text, p_result text, p_for text default 'friends')
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := public.me(); r text := coalesce(p_result, ''); a text := coalesce(p_for, 'friends');
begin
  if v is null or public.is_banned() or exists (select 1 from public.profiles where id = v and (is_page or is_bot)) then raise exception 'not allowed'; end if;
  if p_test = 'brain' then
    insert into public.profile_details (profile_id, brain, brain_for) values (v, r, a)
    on conflict (profile_id) do update set brain = excluded.brain, brain_for = excluded.brain_for;
  elsif p_test = 'feelings' then
    insert into public.profile_details (profile_id, feelings, feelings_for) values (v, r, a)
    on conflict (profile_id) do update set feelings = excluded.feelings, feelings_for = excluded.feelings_for;
  else raise exception 'bad_choice'; end if;
end $$;
revoke all on function public.save_test(text, text, text) from public, anon;
grant execute on function public.save_test(text, text, text) to authenticated;

notify pgrst, 'reload schema';
commit;
