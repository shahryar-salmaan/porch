-- 067: the owner's investigation tool gets an activity summary of an account.
--
-- Same rules as the chat investigation (migrations 013 and 032): OWNER role only, a
-- written reason every time, a recent two-step code, and every look in the audit log.
-- Never give this to admins, moderators or support. Safe to run more than once.
--
-- What it shows: when the account was made and last signed in, how much it posts,
-- comments and messages (last day, week, month), who it messages most, its friends
-- count, reports by and about it, and its other profiles.
-- Passwords are not stored anywhere readable (only a one-way hash), so no one can see them.

create schema if not exists porch_private;
revoke all on schema porch_private from public, anon, authenticated;

-- The owner check shared by the investigation tools.
create or replace function porch_private.require_owner_investigation(p_reason text)
returns void language plpgsql stable security definer set search_path = public as $$
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  if char_length(trim(coalesce(p_reason, ''))) < 10 then raise exception 'reason_required'; end if;
  -- Use signed authentication claims. Refreshing a token does not refresh the MFA time.
  if (auth.jwt()->>'aal') is distinct from 'aal2' or not exists (
    select from jsonb_array_elements(auth.jwt()->'amr') factor
    where factor->>'method' in ('totp','mfa/totp')
      and to_timestamp((factor->>'timestamp')::double precision)
          between now()-interval '10 minutes' and now()+interval '30 seconds'
  ) then raise exception 'recent_verification_required'; end if;
end;
$$;
revoke all on function porch_private.require_owner_investigation(text) from public, anon, authenticated;

create or replace function public.owner_account_activity(p_profile uuid, p_reason text)
returns json language plpgsql security definer set search_path = public, auth as $$
declare
  v_owner uuid := public.owner_of(p_profile);
  v_ids uuid[];
begin
  perform porch_private.require_owner_investigation(p_reason);
  if v_owner is null then raise exception 'not_found'; end if;
  perform public.audit('account.investigate_activity', p_profile, jsonb_build_object('reason', left(trim(p_reason), 500)));
  select array_agg(profile_id) into v_ids from public.profile_owners where owner_id = v_owner;
  return json_build_object(
    'account_created_at', (select created_at from auth.users where id = v_owner),
    'last_sign_in_at',    (select last_sign_in_at from auth.users where id = v_owner),
    'email',              (select email from auth.users where id = v_owner),
    'profiles', (select coalesce(json_agg(json_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name,
                                                            'is_main', po.is_main) order by po.is_main desc, p.username), '[]')
                   from public.profile_owners po join public.profiles p on p.id = po.profile_id where po.owner_id = v_owner),
    'messages_1d',  (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '1 day'),
    'messages_7d',  (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '7 days'),
    'messages_30d', (select count(*) from public.messages where sender_id = any(v_ids) and created_at > now() - interval '30 days'),
    'posts_30d',    (select count(*) from public.posts where author_id = any(v_ids) and created_at > now() - interval '30 days'),
    'comments_30d', (select count(*) from public.comments where author_id = any(v_ids) and created_at > now() - interval '30 days'),
    'friends',      (select count(*) from public.friendships where status = 'accepted' and (requester = any(v_ids) or addressee = any(v_ids))),
    'friend_requests_7d', (select count(*) from public.friendships where requester = any(v_ids) and created_at > now() - interval '7 days'),
    'chats',        (select count(distinct chat_id) from public.chat_members where profile_id = any(v_ids)),
    'reports_about', (select count(*) from public.reports where reported_author = any(v_ids)),
    'reports_made',  (select count(*) from public.reports where reporter = any(v_ids)),
    -- who they messaged most in the last 30 days (one-to-one chats), by messages they sent
    'top_contacts', (select coalesce(json_agg(t order by t.sent desc), '[]') from (
        select other.id, other.username, other.display_name, count(*) as sent
          from public.messages m
          join public.chats c on c.id = m.chat_id and c.kind = 'direct'
          join public.chat_members cm on cm.chat_id = c.id and not (cm.profile_id = any(v_ids))
          join public.profiles other on other.id = cm.profile_id
         where m.sender_id = any(v_ids) and m.created_at > now() - interval '30 days'
         group by other.id, other.username, other.display_name
         order by count(*) desc limit 10) t),
    -- messages a day for the last 14 days
    'messages_by_day', (select coalesce(json_agg(json_build_object('day', d::date, 'n',
          (select count(*) from public.messages where sender_id = any(v_ids) and created_at >= d and created_at < d + interval '1 day')) order by d), '[]')
        from generate_series(date_trunc('day', now()) - interval '13 days', date_trunc('day', now()), interval '1 day') d)
  );
end;
$$;
revoke all on function public.owner_account_activity(uuid, text) from public, anon;
grant execute on function public.owner_account_activity(uuid, text) to authenticated;
