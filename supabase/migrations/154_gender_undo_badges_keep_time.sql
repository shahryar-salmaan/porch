-- Porch 154, the owner's wishes. Safe to run more than once.
--  1. Gender is one of the About details, like city or pronouns, with its own "who can see this". It can be chosen
--     while signing up. Answers given before (151) were promised never to show: they stay in person_facts, for totals only.
--  2. The owner can undo a badge taken away or given through a request or the recheck list.
--  3. Time in Porch is kept, not deleted after 90 days; the owner's "Top people" can count all of it.
begin;

alter table public.profile_details add column if not exists gender text not null default '';
alter table public.profile_details drop constraint if exists profile_details_gender_check;
alter table public.profile_details add constraint profile_details_gender_check check (gender in ('', 'female', 'male', 'private'));
grant insert (gender), update (gender) on public.profile_details to authenticated;

create function pg_temp.fn(p regprocedure) returns text language sql as $$ select replace(pg_get_functiondef(p), chr(13), '') $$;
-- one piece of a function for another; it must be there
create function pg_temp.swap(d text, a text, b text) returns text language plpgsql as $$
begin
  if position(a in d) = 0 then raise exception 'migration 154: not found: %', left(a, 60); end if;
  return replace(d, a, b);
end $$;

do $$
declare d text; f text;
begin
  d := pg_temp.fn('public.profile_details_clean()');
  if d not like '%''gender''%' then execute pg_temp.swap(d, '''links''];', '''links'',''gender''];'); end if;

  d := pg_temp.fn('public.profile_about(uuid)');
  if d not like '%gender%' then
    d := pg_temp.swap(d, 'field_visibility jsonb)', 'field_visibility jsonb, gender text)');
    d := pg_temp.swap(d, ' as see_links', ' as see_links,
           (d.full or (d.reach and d.gender <> ''private'' and public.about_allows(coalesce(d.field_visibility->>''gender'', d.visibility), d.friends))) as see_gender');
    d := pg_temp.swap(d, 'else ''{}''::jsonb end' || chr(10) || '    from s', 'else ''{}''::jsonb end,
         case when s.see_gender then s.gender else '''' end' || chr(10) || '    from s');
    drop function public.profile_about(uuid);
    execute d;
  end if;

  -- "View as": the same rule
  d := pg_temp.fn('public.profile_preview(text,uuid)');
  if d not like '%gender%' then
    d := pg_temp.swap(d, '''birth_year_hidden'', d.birthday is not null', '''gender'', case when d.gender = ''private'' then '''' else d.gender end, ''birth_year_hidden'', d.birthday is not null');
    execute pg_temp.swap(d, '(''links'', ''links'', ''[]'')', '(''links'', ''links'', ''[]''), (''gender'', ''gender'', ''""'')');
  end if;

  d := pg_temp.fn('public.handle_new_user()');
  if d not like '%gender%' then
    execute pg_temp.swap(d, chr(10) || '  return new;', '
  if new.raw_user_meta_data ->> ''gender'' in (''female'', ''male'', ''private'') then
    insert into public.profile_details (profile_id, gender) values (v_profile, new.raw_user_meta_data ->> ''gender'') on conflict (profile_id) do nothing;
  end if;
  return new;');
  end if;

  d := pg_temp.fn('public.owner_insights()');
  if d not like '%nullif(d.gender%' then execute pg_temp.swap(d, 'f.gender,', 'coalesce(nullif(d.gender, ''''), f.gender) as gender,'); end if;

  d := pg_temp.fn('public.owner_undo(bigint)');
  if d not like '%verification.removed%' then
    execute pg_temp.swap(d, '  when ''staff.role_changed'' then', '  when ''verification.approved'' then
    if (select verified from public.profiles where id = a.target_profile) is distinct from d ->> ''kind'' then raise exception ''undo_changed''; end if;
    perform public.set_verified(a.target_profile, null);
  when ''verification.removed'' then
    if d ->> ''kind'' is null or (select verified from public.profiles where id = a.target_profile) is not null then raise exception ''undo_changed''; end if;
    if d ->> ''kind'' = ''person'' then   -- the old badge, which set_verified gives no more
      update public.profiles set verified = ''person'' where id = a.target_profile;
      perform public.mark_verified_checked(a.target_profile);
      perform public.audit(''verification.set'', a.target_profile, jsonb_build_object(''from'', null, ''to'', ''person''));
    else perform public.set_verified(a.target_profile, d ->> ''kind''); end if;
    perform public.give_notice(a.target_profile, ''message'', ''Your badge is back'', ''We looked again, and your verified badge is back on your profile. Sorry for the trouble.'');
  when ''staff.role_changed'' then');
  end if;

  d := pg_temp.fn('porch_private.tidy_daily()');
  if d like '%app_time%' then execute pg_temp.swap(d, '  delete from public.app_time where day < current_date - 90;' || chr(10), ''); end if;

  foreach f in array array['public.owner_most_active(integer)', 'public.owner_top_chatters(integer)', 'public.owner_top_callers(integer)', 'public.owner_top_posters(integer)'] loop
    d := pg_temp.fn(f::regprocedure);
    if d not like '%36500%' then execute pg_temp.swap(d, 'coalesce(p_days, 7), 1), 30)', 'coalesce(p_days, 7), 1), 36500)'); end if;
  end loop;
end $$;
drop function pg_temp.fn(regprocedure);
drop function pg_temp.swap(text, text, text);
revoke all on function public.profile_about(uuid) from public, anon;
grant execute on function public.profile_about(uuid) to authenticated;

/** Home's question: into the About of the profile in use, shown to whom About is shown. */
create or replace function public.tell_gender(p_gender text)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if public.me() is null or exists (select 1 from public.profiles where id = public.me() and (is_page or is_bot)) then raise exception 'not_allowed'; end if;
  if p_gender is null or p_gender not in ('female', 'male', 'private') then raise exception 'bad_choice'; end if;
  insert into public.profile_details (profile_id, gender) values (public.me(), p_gender)
  on conflict (profile_id) do update set gender = excluded.gender;
end;
$$;
revoke all on function public.tell_gender(text) from public, anon;
grant execute on function public.tell_gender(text) to authenticated;
notify pgrst, 'reload schema';

commit;
