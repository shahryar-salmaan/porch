-- 194: finer powers for the team, chosen by the owner person by person, and two names for two things.
--  1. appeals.handle: answering appeals is a power of its own (the owner's wish). Before, whoever could limit or suspend people
--     also answered their appeals. The usual ones: owner and admin. Still never the one who took the decision (except the owner).
--  2. Removing things is four powers: posts (content.remove, as before), comments, stories, reported messages. And the words of a
--     reported message need reports.messages beside reports.view. Everybody on the team keeps what they could do.
--  3. The owner can also take away "numbers" and "look people up", give the audit log and email addresses without the Admin role,
--     and say for how many days at most somebody may suspend or limit (staff_roles.most_days; 30 = as before).
--  4. Two new roles: Appeal reviewer (appeals) and Reviewer (appeals and verified ticks together, for a small team).
--     The role verifier is called Verification reviewer now.
--  5. "Badge" is now only for the collection on a profile. The sign beside a name is the "verified tick".
-- Safe to run more than once.
begin;

alter table public.staff_roles drop constraint if exists staff_roles_role_check;
alter table public.staff_roles add constraint staff_roles_role_check
  check (role in ('owner', 'admin', 'safety', 'moderator', 'reviewer', 'verifier', 'appeals', 'community', 'bots', 'support'));
create or replace function public.staff_rank(p_role text)
returns int language sql immutable set search_path = public as $$
  select case p_role when 'owner' then 4 when 'admin' then 3 when 'safety' then 2 when 'moderator' then 2 when 'reviewer' then 1
    when 'verifier' then 1 when 'appeals' then 1 when 'community' then 1 when 'bots' then 1 when 'support' then 1 else 0 end;
$$;
alter table public.staff_roles add column if not exists most_days int not null default 30;
do $$ begin
  if not exists (select 1 from pg_constraint where conname = 'staff_roles_most_days_check') then
    alter table public.staff_roles add constraint staff_roles_most_days_check check (most_days between 1 and 30);
  end if;
  -- who was given or refused the bigger power keeps it that way in its parts (only the first time)
  if not 'comments.remove' = any (public.role_permissions('owner')) then
    update public.staff_roles set extra = extra || array['comments.remove', 'stories.remove', 'messages.remove'] where 'content.remove' = any (extra);
    update public.staff_roles set without = without || array['comments.remove', 'stories.remove', 'messages.remove'] where 'content.remove' = any (without);
    update public.staff_roles set extra = extra || array['reports.messages'] where 'reports.view' = any (extra);
    update public.staff_roles set without = without || array['reports.messages'] where 'reports.view' = any (without);
  end if;
end $$;

create or replace function public.role_permissions(p_role text)
returns text[] language sql immutable set search_path = public as $$
  select case p_role
    when 'owner' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'roles.manage_admins', 'verification.review', 'reports.view', 'reports.messages',
                            'reports.resolve', 'content.remove', 'comments.remove', 'stories.remove', 'messages.remove', 'bots.review', 'audit.view', 'platform.config',
                            'users.restrict', 'content.boost', 'badges.manage', 'announce.send', 'notice.send', 'problems.handle', 'appeals.handle']
    when 'admin' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'verification.review', 'reports.view', 'reports.messages', 'reports.resolve',
                            'content.remove', 'comments.remove', 'stories.remove', 'messages.remove', 'bots.review', 'audit.view', 'users.restrict', 'content.boost',
                            'announce.send', 'notice.send', 'problems.handle', 'appeals.handle']
    when 'safety' then array['stats.view', 'users.view', 'users.suspend', 'users.ban', 'roles.view', 'reports.view', 'reports.messages',
                             'reports.resolve', 'content.remove', 'comments.remove', 'stories.remove', 'messages.remove', 'users.restrict', 'notice.send']
    when 'moderator' then array['stats.view', 'users.view', 'users.suspend', 'roles.view', 'reports.view', 'reports.messages',
                                'reports.resolve', 'content.remove', 'comments.remove', 'stories.remove', 'messages.remove', 'users.restrict', 'notice.send']
    when 'verifier' then array['stats.view', 'users.view', 'roles.view', 'verification.review', 'notice.send']
    when 'appeals' then array['stats.view', 'users.view', 'roles.view', 'appeals.handle', 'notice.send']
    when 'reviewer' then array['stats.view', 'users.view', 'roles.view', 'appeals.handle', 'verification.review', 'notice.send']
    when 'community' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'reports.messages', 'content.boost', 'announce.send', 'notice.send']
    when 'bots' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'reports.messages', 'bots.review']
    when 'support' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'reports.messages', 'problems.handle']
    else array[]::text[] end;
$$;

-- Not here, so only with the role itself: choosing staff (admin) and Porch's settings (owner).
create or replace function porch_private.powers_to_give()
returns text[] language sql immutable set search_path = '' as $$
  select array['stats.view', 'users.view', 'users.email', 'audit.view', 'reports.view', 'reports.messages', 'reports.resolve', 'content.remove', 'comments.remove',
               'stories.remove', 'messages.remove', 'users.restrict', 'users.suspend', 'users.ban', 'appeals.handle', 'verification.review',
               'badges.manage', 'content.boost', 'bots.review', 'announce.send', 'notice.send', 'problems.handle'];
$$;

-- Patches a function that is there already; says so when it looks different. Gone again at the end.
create or replace function porch_private.patch_194(f regprocedure, was text, now text) returns void language plpgsql set search_path = '' as $$
declare d text := replace(pg_get_functiondef(f), chr(13), '');
begin
  if position(now in d) > 0 then return; end if;
  if position(was in d) = 0 then raise exception 'migration 194: % looks different (%)', f, was; end if;
  execute replace(d, was, now);
end $$;

-- ------------------------------------------------------------------ the owner's choices
do $$
declare d text;
begin
  if to_regprocedure('public.set_staff_powers(uuid,text[])') is not null then
    d := replace(pg_get_functiondef('public.set_staff_powers(uuid,text[])'::regprocedure), chr(13), '');
    if position('(p_profile uuid, p_powers text[])' in d) = 0 or position('x not in (''roles.view'', ''stats.view'', ''users.view'')' in d) = 0
       or position('set extra = v_extra, without = v_without where' in d) = 0 or position('''taken'', v_without' in d) = 0
       then raise exception 'migration 194: set_staff_powers looks different'; end if;
    d := replace(d, '(p_profile uuid, p_powers text[])', '(p_profile uuid, p_powers text[], p_most_days int default null)');
    d := replace(d, 'x not in (''roles.view'', ''stats.view'', ''users.view'')', 'x <> ''roles.view''');
    d := replace(d, 'set extra = v_extra, without = v_without where', 'set extra = v_extra, without = v_without, most_days = greatest(1, least(30, coalesce(p_most_days, most_days))) where');
    d := replace(d, '''taken'', v_without', '''taken'', v_without, ''days'', coalesce(p_most_days, s.most_days)');
    drop function public.set_staff_powers(uuid, text[]);
    execute d;
  end if;
end $$;
revoke all on function public.set_staff_powers(uuid, text[], int) from public, anon;
grant execute on function public.set_staff_powers(uuid, text[], int) to authenticated;
select porch_private.patch_194('public.set_staff_role(uuid,text)', 'extra = ''{}'', without = ''{}''', 'extra = ''{}'', without = ''{}'', most_days = 30');
select porch_private.patch_194('public.staff_team()', '''custom'', s.extra <> ''{}'' or s.without <> ''{}'',', '''custom'', s.extra <> ''{}'' or s.without <> ''{}'' or s.most_days <> 30, ''most_days'', s.most_days,');

-- For how many days somebody may suspend or limit at most. Null: no such limit for them.
create or replace function porch_private.most_days()
returns int language sql stable security definer set search_path = '' as $$
  select most_days from public.staff_roles where owner_id = auth.uid() and role <> 'owner' and most_days < 30;
$$;
revoke all on function porch_private.most_days() from public, anon, authenticated;
select porch_private.patch_194('public.suspend_profile_owner(uuid,text,integer)', E'  if coalesce(p_days, 0) not between 1 and 30 then',
  E'  if p_days > porch_private.most_days() then raise exception ''too_long_for_you'' using hint = porch_private.most_days()::text; end if;\n  if coalesce(p_days, 0) not between 1 and 30 then');
select porch_private.patch_194('public.limit_person(uuid,boolean,boolean,boolean,integer,text)', E'  if v_any and v_why = '''' and',
  E'  if v_any and coalesce(p_days, 9999) > porch_private.most_days() then raise exception ''too_long_for_you'' using hint = porch_private.most_days()::text; end if;\n  if v_any and v_why = '''' and');
select porch_private.patch_194('public.set_restrictions(uuid,boolean,boolean,boolean,integer,text)', E'  if not (p_messages or p_comments or p_posts) then\n',
  E'  if (p_messages or p_comments or p_posts) and coalesce(p_days, 9999) > porch_private.most_days() then raise exception ''too_long_for_you'' using hint = porch_private.most_days()::text; end if;\n  if not (p_messages or p_comments or p_posts) then\n');

-- ------------------------------------------------------------------ removing, each kind by itself
select porch_private.patch_194('public.mod_remove_comment(bigint,text)', 'has_perm(''content.remove'')', 'has_perm(''comments.remove'')');
select porch_private.patch_194('public.admin_comments(text,uuid,integer,integer)', 'has_perm(''content.remove'')', 'has_perm(''comments.remove'')');
select porch_private.patch_194('public.mod_remove_story(bigint,text)', 'has_perm(''content.remove'')', 'has_perm(''stories.remove'')');
select porch_private.patch_194('public.admin_remove_message(bigint)', 'has_perm(''content.remove'')', 'has_perm(''messages.remove'')');
select porch_private.patch_194('public.resolve_report(bigint,text,text)', 'has_perm(''content.remove'')',
  'has_perm(case when r.comment_id is not null then ''comments.remove'' when r.message_id is not null then ''messages.remove'' else ''content.remove'' end)');

-- ------------------------------------------------------------------ the words of reported messages
-- A report whose message is gone keeps its words, so everything that isn't about a post or comment counts as a message.
select porch_private.patch_194('public.mod_reports(boolean,integer)', 'r.reported_body, r.reported_image,',
  'case when w.may or r.post_id is not null or r.comment_id is not null then r.reported_body end, case when w.may or r.post_id is not null or r.comment_id is not null then r.reported_image end,');
select porch_private.patch_194('public.mod_reports(boolean,integer)', E'      from public.reports r\n      left join', E'      from public.reports r cross join (select public.has_perm(''reports.messages'') as may) w\n      left join');
drop policy if exists "admins read reports" on public.reports;
create policy "admins read reports" on public.reports for select to authenticated
  using ((select public.has_perm('reports.view')) and (post_id is not null or comment_id is not null or (select public.has_perm('reports.messages'))));
do $$
declare q text := (select qual from pg_policies where schemaname = 'public' and tablename = 'messages' and policyname = 'see messages in your chats');
begin
  if q like '%reports.messages%' then return; end if;
  if q is null or position('has_perm(''reports.view''::text)' in q) = 0 then raise exception 'migration 194: the rule for reading messages looks different'; end if;
  execute 'alter policy "see messages in your chats" on public.messages using (' || replace(q, 'has_perm(''reports.view''::text)', 'has_perm(''reports.messages''::text)') || ')';
end $$;

-- ------------------------------------------------------------------ appeals
create or replace function porch_private.may_answer_appeal(p_kind text)
returns boolean language sql stable security definer set search_path = '' as $$ select public.has_perm('appeals.handle') $$;
-- Older apps still show the page to everyone who may limit people: an empty list, not an error.
select porch_private.patch_194('public.staff_appeals(boolean,bigint)', 'not (public.has_perm(''users.restrict'') or public.has_perm(''users.suspend'') or public.has_perm(''users.ban''))',
  'not (public.has_perm(''appeals.handle'') or public.has_perm(''users.restrict'') or public.has_perm(''users.suspend'') or public.has_perm(''users.ban''))');
-- Saying yes lifts it, also for somebody who can't suspend or ban people themselves.
select porch_private.patch_194('public.answer_appeal(bigint,boolean,text)', '    perform public.unban_profile_owner(a.profile_id);',
  '    delete from public.banned_accounts where owner_id = a.owner_id and created_at = a.decided;
    perform public.audit(''user.unbanned'', a.profile_id, jsonb_build_object(''was_suspension'', a.kind = ''suspension'', ''until'', a.about -> ''until'', ''was_for'', a.about -> ''why''));');

-- ------------------------------------------------------------------ "verified tick", not "badge"
select porch_private.patch_194('public.recheck_verified(uuid,boolean,text)', '''Your verified badge was removed''', '''Your verified tick was removed''');
select porch_private.patch_194('public.recheck_verified(uuid,boolean,text)', 'We rechecked every verified badge, and yours doesn''''t fit what the badge is for.', 'We rechecked every verified tick, and yours doesn''''t fit what the tick is for.');
select porch_private.patch_194('public.recheck_verified(uuid,boolean,text)', 'There are badges for creators', 'There are ticks for creators');
select porch_private.patch_194('public.recheck_verified(uuid,boolean,text)', 'Apply for the ID badge with', 'Apply for the ID tick with');
select porch_private.patch_194('public.owner_undo(bigint)', '''Your badge is back'', ''We looked again, and your verified badge is back on your profile.', '''Your verified tick is back'', ''We looked again, and your verified tick is back beside your name.');

drop function porch_private.patch_194(regprocedure, text, text);
notify pgrst, 'reload schema';
commit;
