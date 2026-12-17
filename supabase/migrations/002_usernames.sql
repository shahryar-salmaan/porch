-- ============================================================
-- Usernames can now have dots and dashes (like shahryar.salmaan),
-- and the sign-up page checks usernames live while you type.
-- Paste this whole file into Supabase > SQL Editor > New query and press Run.
-- ============================================================

create or replace function public.valid_username(u text)
returns boolean language sql immutable set search_path = public as $$
  select coalesce(u ~ '^[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]$' and u !~ '[._-]{2}', false);
$$;

alter table public.profiles drop constraint if exists profiles_username_check;
alter table public.profiles add constraint profiles_username_check check (public.valid_username(username));

create or replace function public.username_status(p_username text)
returns text language plpgsql stable security definer set search_path = public as $$
declare
  v text := lower(trim(p_username));
begin
  if not public.valid_username(v) or v ~ 'bot$' then return 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v) then return 'taken'; end if;
  return 'ok';
end;
$$;

create or replace function public.check_signup(p_code text, p_username text)
returns text language plpgsql stable security definer set search_path = public as $$
begin
  if not exists (select 1 from public.invite_codes
                 where code = upper(trim(p_code)) and uses_left > 0) then
    return 'bad_code';
  end if;
  if not public.valid_username(p_username) or p_username ~ 'bot$' then
    return 'bad_username';
  end if;
  if exists (select 1 from public.profiles where username = p_username) then
    return 'taken';
  end if;
  return null;
end;
$$;

create or replace function public.create_profile(p_username text, p_display_name text)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(p_username));
  v_name     text := nullif(trim(p_display_name), '');
  v_id       uuid;
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;
  if (select count(*) from public.profile_owners where owner_id = auth.uid() and not is_main) >= 3 then
    raise exception 'limit';
  end if;
  if public.is_banned() then
    raise exception 'banned';
  end if;
  if not public.valid_username(v_username) or v_username ~ 'bot$' then
    raise exception 'bad_username';
  end if;
  if exists (select 1 from public.profiles where username = v_username) then
    raise exception 'taken';
  end if;
  insert into public.profiles (username, display_name)
  values (v_username, coalesce(v_name, v_username))
  returning id into v_id;
  insert into public.profile_owners (profile_id, owner_id, is_main) values (v_id, auth.uid(), false);
  return v_id;
end;
$$;

create or replace function public.create_bot(p_username text, p_display_name text)
returns json language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(p_username));
  v_id uuid;
  v_key text := public.new_bot_key();
begin
  if auth.uid() is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if (select count(*) from public.bots where owner_id = auth.uid()) >= 3 then raise exception 'limit'; end if;
  if not public.valid_username(v_username) or v_username !~ 'bot$' then raise exception 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v_username) then raise exception 'taken'; end if;
  insert into public.profiles (username, display_name, is_bot, status_visibility)
  values (v_username, coalesce(nullif(left(trim(p_display_name), 40), ''), v_username), true, 'everyone')
  returning id into v_id;
  insert into public.bots (profile_id, owner_id, key_hash) values (v_id, auth.uid(), public.hash_key(v_key));
  return json_build_object('profile_id', v_id, 'key', v_key);
end;
$$;

create or replace function public.create_page(p_username text, p_name text, p_category text)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  v_username text := lower(trim(p_username));
  v_id uuid;
begin
  if auth.uid() is null or public.is_banned() then raise exception 'not_allowed'; end if;
  if (select count(*) from public.page_admins where owner_id = auth.uid() and role = 'owner') >= 5 then
    raise exception 'limit';
  end if;
  if not public.valid_username(v_username) or v_username ~ 'bot$' then raise exception 'bad_username'; end if;
  if exists (select 1 from public.profiles where username = v_username) then raise exception 'taken'; end if;
  insert into public.profiles (username, display_name, is_page, page_category, status_visibility)
  values (v_username, coalesce(nullif(left(trim(p_name), 40), ''), v_username), true, left(coalesce(p_category, ''), 40), 'nobody')
  returning id into v_id;
  insert into public.page_admins (page_id, owner_id, added_via, role) values (v_id, auth.uid(), public.me(), 'owner');
  return v_id;
end;
$$;

create or replace function public.messages_after_insert()
returns trigger language plpgsql security definer set search_path = public as $$
declare
  v_kind text;
  v_user uuid;
begin
  update public.chats set last_message_at = new.created_at where id = new.chat_id returning kind into v_kind;
  update public.chat_members set last_read_id = new.id where chat_id = new.chat_id and profile_id = new.sender_id;
  -- a hidden one-to-one chat comes back to the top when a new message arrives
  update public.chat_members set hidden = false where chat_id = new.chat_id and hidden;
  if v_kind = 'group' and new.body ~ '@[A-Za-z0-9]' then
    for v_user in
      select m.profile_id from public.chat_members m
      join public.profiles p on p.id = m.profile_id
      where m.chat_id = new.chat_id
        and p.username in (select lower(x[1]) from regexp_matches(new.body, '@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])', 'g') as x)
    loop
      perform public.notify(v_user, new.sender_id, 'mention', null, new.chat_id);
    end loop;
  end if;
  return null;
end;
$$;

grant execute on function public.username_status(text) to anon, authenticated;
