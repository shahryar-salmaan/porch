-- 180: how you changed over the years. Each time someone saves a result of the personality, brain or EQ test, it is also
-- written down with its day, for that person alone: nobody else can read it, also not in "See as them". Results are deleted
-- one by one, or with the profile. The profile goes on showing only the newest. Safe to run more than once.
begin;

create table if not exists public.test_results (
  id bigint generated always as identity primary key,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  test text not null check (test in ('personality', 'brain', 'feelings')),
  result text not null,
  taken_at timestamptz not null default now()
);
create index if not exists test_results_mine_idx on public.test_results (profile_id, test, taken_at desc);
alter table public.test_results enable row level security;
revoke all on table public.test_results from public, anon, authenticated;
grant select, delete on table public.test_results to authenticated;
drop policy if exists "read your own results" on public.test_results;
create policy "read your own results" on public.test_results for select to authenticated
  using (profile_id = (select public.me()) and nullif((select current_setting('porch.view_profile', true)), '') is null);
drop policy if exists "delete your own results" on public.test_results;
create policy "delete your own results" on public.test_results for delete to authenticated
  using (profile_id = (select public.me()) and nullif((select current_setting('porch.view_profile', true)), '') is null);

-- p_new: true when the test was just taken, false when only "who can see this" changed; older apps say nothing, then a result
-- that differs from the last one is a new one.
create or replace function porch_private.note_test(p_profile uuid, p_test text, p_result text, p_new boolean)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare last public.test_results;
begin
  if p_result = '' or p_new is false then return; end if;
  select * into last from public.test_results where profile_id = p_profile and test = p_test order by taken_at desc, id desc limit 1;
  if last.result = p_result and (p_new is null or last.taken_at > now() - interval '5 minutes') then return; end if;   -- sent twice
  insert into public.test_results (profile_id, test, result) values (p_profile, p_test, p_result);
  delete from public.test_results where id in (
    select id from public.test_results where profile_id = p_profile and test = p_test order by taken_at desc, id desc offset 200);
end $$;
revoke all on function porch_private.note_test(uuid, text, text, boolean) from public, anon, authenticated;

drop function if exists public.save_personality(text, text);
create or replace function public.save_personality(p_result text, p_for text default 'friends', p_new boolean default null)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := public.me();
begin
  if v is null or public.is_banned() or exists (select 1 from public.profiles where id = v and (is_page or is_bot)) then raise exception 'not allowed'; end if;
  insert into public.profile_details (profile_id, personality, personality_for) values (v, coalesce(p_result, ''), coalesce(p_for, 'friends'))
  on conflict (profile_id) do update set personality = excluded.personality, personality_for = excluded.personality_for;
  perform porch_private.note_test(v, 'personality', coalesce(p_result, ''), p_new);
end $$;
revoke all on function public.save_personality(text, text, boolean) from public, anon;
grant execute on function public.save_personality(text, text, boolean) to authenticated;

drop function if exists public.save_test(text, text, text);
create or replace function public.save_test(p_test text, p_result text, p_for text default 'friends', p_new boolean default null)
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
  perform porch_private.note_test(v, p_test, r, p_new);
end $$;
revoke all on function public.save_test(text, text, text, boolean) from public, anon;
grant execute on function public.save_test(text, text, text, boolean) to authenticated;

-- What people have now is their first result (the tests are only days old, so the day is nearly right).
insert into public.test_results (profile_id, test, result, taken_at)
select d.profile_id, x.test, x.result, coalesce(d.updated_at, now())
from public.profile_details d
cross join lateral (values ('personality', d.personality), ('brain', d.brain), ('feelings', d.feelings)) as x(test, result)
where x.result <> '' and not exists (select 1 from public.test_results r where r.profile_id = d.profile_id and r.test = x.test);

notify pgrst, 'reload schema';
commit;
