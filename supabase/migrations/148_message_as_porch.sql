-- Porch database update 148: "Message as Porch" is a power of its own. Safe to run again.
-- Before, only staff who can limit people could write to somebody as Porch. A badge reviewer often has to (a page can't
-- be messaged in a chat), so they get it now, and the owner can give it to anyone in the team or take it away.
-- Who sent it stays in the audit log; the person only sees "From Porch".

do $$
begin
  -- Whoever lost or got "Limit people" by hand keeps what they had. Only the first time: later it is the owner's choice.
  if not 'notice.send' = any (public.role_permissions('verifier')) then
    update public.staff_roles set without = array_append(without, 'notice.send')
     where 'users.restrict' = any (without) and not 'notice.send' = any (without);
    update public.staff_roles set extra = array_append(extra, 'notice.send')
     where 'users.restrict' = any (extra) and role in ('support', 'bots') and not 'notice.send' = any (extra);
  end if;
end $$;

create or replace function public.role_permissions(p_role text)
returns text[] language sql immutable set search_path = public as $$
  select case p_role
    when 'owner' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'roles.manage_admins', 'verification.review', 'reports.view',
                            'reports.resolve', 'content.remove', 'bots.review', 'audit.view', 'platform.config',
                            'users.restrict', 'content.boost', 'badges.manage', 'announce.send', 'notice.send']
    when 'admin' then array['stats.view', 'users.view', 'users.email', 'users.suspend', 'users.ban', 'roles.view',
                            'roles.manage', 'verification.review', 'reports.view', 'reports.resolve',
                            'content.remove', 'bots.review', 'audit.view', 'users.restrict', 'content.boost', 'badges.manage',
                            'announce.send', 'notice.send']
    when 'safety' then array['stats.view', 'users.view', 'users.suspend', 'users.ban', 'roles.view', 'reports.view',
                             'reports.resolve', 'content.remove', 'users.restrict', 'notice.send']
    when 'moderator' then array['stats.view', 'users.view', 'users.suspend', 'roles.view', 'reports.view',
                                'reports.resolve', 'content.remove', 'users.restrict', 'notice.send']
    when 'verifier' then array['stats.view', 'users.view', 'roles.view', 'verification.review', 'badges.manage', 'notice.send']
    when 'community' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'content.boost', 'badges.manage', 'announce.send', 'notice.send']
    when 'bots' then array['stats.view', 'users.view', 'roles.view', 'reports.view', 'bots.review']
    when 'support' then array['stats.view', 'users.view', 'roles.view', 'reports.view']
    else array[]::text[] end;
$$;

create or replace function porch_private.powers_to_give()
returns text[] language sql immutable set search_path = '' as $$
  select array['reports.view', 'reports.resolve', 'content.remove', 'users.restrict', 'users.suspend', 'users.ban',
               'verification.review', 'badges.manage', 'content.boost', 'bots.review', 'announce.send', 'notice.send'];
$$;

-- Written to a page: the person who made the page gets it too, on their own main profile, or they would only see it
-- after switching to the page. Staff are never told who that is.
create or replace function public.send_notice(p_profile uuid, p_title text, p_body text, p_link text default null)
returns bigint language plpgsql security definer set search_path = public as $$
declare
  v_title text := trim(coalesce(p_title, ''));
  v_body text := trim(coalesce(p_body, ''));
  v_link text := nullif(trim(coalesce(p_link, '')), '');
  v_id bigint;
  v_page text;
  v_person uuid;
begin
  if not public.has_perm('notice.send') then raise exception 'not_allowed'; end if;
  if v_title = '' or v_body = '' or char_length(v_title) > 120 or char_length(v_body) > 2000
     or (v_link is not null and v_link !~ '^https://') then
    raise exception 'bad_notice';
  end if;
  if not exists (select 1 from public.profiles where id = p_profile) then raise exception 'not found'; end if;
  v_id := public.give_notice(p_profile, 'message', v_title, v_body, v_link);
  select display_name into v_page from public.profiles where id = p_profile and is_page;
  if v_page is not null then
    for v_person in select o.profile_id from public.page_admins a join public.profile_owners o on o.owner_id = a.owner_id and o.is_main
                     where a.page_id = p_profile and a.role = 'owner' limit 3 loop
      perform public.give_notice(v_person, 'message', left(v_title, 120), left('About your page ' || v_page || E':\n\n' || v_body, 2000), v_link);
    end loop;
  end if;
  perform public.audit('notice.sent', p_profile, jsonb_build_object('notice_id', v_id, 'title', left(v_title, 120)));
  return v_id;
end;
$$;
revoke execute on function public.send_notice(uuid, text, text, text) from public, anon;
grant execute on function public.send_notice(uuid, text, text, text) to authenticated;

notify pgrst, 'reload schema';
