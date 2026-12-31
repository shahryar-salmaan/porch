-- 176: the Browser is the same on all your phones: sign-ins, saved passwords, bookmarks, history, tabs and settings.
-- Everything is locked on the phone (AES-256) before it comes here. The key is locked with a password only the person
-- knows, so nobody at Porch, no backup and no thief of the database can read any of it. Even the names of the sites
-- aren't here: a row's id is a scrambled one.
-- Read and written only through the functions below. Only adds. Safe to run more than once.
begin;

create table if not exists public.browser_keys (
  profile_id uuid primary key references public.profiles(id) on delete cascade,
  id         uuid not null default gen_random_uuid(),   -- a new one after "start again": older phones then stop
  lock       text not null check (char_length(lock) between 40 and 600),
  created_at timestamptz not null default now()
);
create table if not exists public.browser_items (
  profile_id uuid not null references public.profiles(id) on delete cascade,
  id         text not null check (id ~ '^[0-9a-f]{64}$'),
  data       text not null check (char_length(data) <= 400000),
  rev        bigint not null,
  primary key (profile_id, id)
);
create index if not exists browser_items_rev_idx on public.browser_items (profile_id, rev);
create sequence if not exists public.browser_rev;

alter table public.browser_keys enable row level security;
alter table public.browser_items enable row level security;
-- no policies and no rights: only the functions reach them
revoke all on public.browser_keys, public.browser_items from public, anon, authenticated;
revoke all on sequence public.browser_rev from public, anon, authenticated;

do $do$
declare d text := pg_get_functiondef('porch_private.rule_catalog()'::regprocedure);
begin
  if position('browser.sync_mb' in d) = 0 then
    if position('    ('||chr(39)||'bots.on'||chr(39) in d) = 0 then raise exception 'migration 176: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', '    (''browser.sync_mb'',           ''Mini apps'',    ''Browser on all phones'',              ''MB each person may keep, locked, so their Browser is the same on every phone. 0 turns it off.'', 5, 0, 50),
    (''bots.on''');
  end if;
end $do$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

-- The profile that may use this: never in the owner's view of somebody else, never someone suspended.
create or replace function porch_private.browser_me()
returns uuid language plpgsql stable security definer set search_path = public, pg_temp as $$
declare v uuid;
begin
  if coalesce(current_setting('porch.view_as', true), '') <> '' then raise exception 'not in this view'; end if;
  v := public.me();
  if v is null or public.is_banned() then raise exception 'not allowed'; end if;
  return v;
end $$;
revoke all on function porch_private.browser_me() from public, anon, authenticated;

-- What changed since the last time, at most about 1 MB at once ("more" says that there is more).
create or replace function public.browser_sync_get(p_after bigint default 0)
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me(); k public.browser_keys; got jsonb; last bigint; more boolean;
begin
  select * into k from public.browser_keys where profile_id = v;
  if k.id is null or public.rule('browser.sync_mb') = 0 then return jsonb_build_object('on', public.rule('browser.sync_mb') > 0); end if;
  with ready as (
    select i.id, i.data, i.rev, sum(char_length(i.data)) over (order by i.rev) as so_far, row_number() over (order by i.rev) as n
      from (select * from public.browser_items where profile_id = v and rev > p_after order by rev limit 200) i)
  select coalesce(jsonb_agg(jsonb_build_object('id', id, 'data', data, 'rev', rev) order by rev), '[]'), max(rev) into got, last from ready where n = 1 or so_far <= 1000000;
  more := last is not null and exists (select 1 from public.browser_items where profile_id = v and rev > last);
  return jsonb_build_object('on', true, 'key', k.id, 'lock', k.lock, 'items', got, 'more', more);
end $$;

-- Starts it. When another phone was first, that one's key stands and is given back.
create or replace function public.browser_sync_start(p_lock text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me(); k public.browser_keys;
begin
  if public.rule('browser.sync_mb') = 0 then raise exception 'not allowed'; end if;
  insert into public.browser_keys (profile_id, lock) values (v, p_lock) on conflict (profile_id) do nothing;
  select * into k from public.browser_keys where profile_id = v;
  return jsonb_build_object('key', k.id, 'lock', k.lock);
end $$;

-- Saves items [{id, data, rev}]; rev is the one the phone knows (0: new). One that another phone changed meanwhile
-- isn't touched and comes back, for the phone to put the two together.
create or replace function public.browser_sync_put(p_key uuid, p_items jsonb)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me(); it record; have public.browser_items; r bigint; saved jsonb := '[]'; newer jsonb := '[]';
begin
  if jsonb_typeof(p_items) is distinct from 'array' or jsonb_array_length(p_items) > 100 then raise exception 'too many items'; end if;
  -- one phone after the other, so numbers become visible in their order
  perform 1 from public.browser_keys where profile_id = v and id = p_key for update;
  if not found then return jsonb_build_object('gone', true); end if;
  for it in select x->>'id' as id, x->>'data' as data, coalesce((x->>'rev')::bigint, 0) as rev from jsonb_array_elements(p_items) x loop
    select * into have from public.browser_items where profile_id = v and id = it.id;
    if have.id is not null and have.rev <> it.rev then
      newer := newer || jsonb_build_object('id', have.id, 'data', have.data, 'rev', have.rev);
      continue;
    end if;
    r := nextval('public.browser_rev');
    insert into public.browser_items (profile_id, id, data, rev) values (v, it.id, it.data, r)
      on conflict (profile_id, id) do update set data = excluded.data, rev = excluded.rev;
    saved := saved || jsonb_build_object('id', it.id, 'rev', r);
  end loop;
  if (select count(*) > 800 or coalesce(sum(char_length(data)), 0) > public.rule('browser.sync_mb') * 1000000 from public.browser_items where profile_id = v)
    then raise exception 'browser is full'; end if;
  return jsonb_build_object('saved', saved, 'newer', newer);
end $$;

-- Takes everything away from the server. What is on the phones stays there.
create or replace function public.browser_sync_stop()
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me();
begin
  delete from public.browser_keys where profile_id = v;
  delete from public.browser_items where profile_id = v;
end $$;

revoke all on function public.browser_sync_get(bigint), public.browser_sync_start(text), public.browser_sync_put(uuid, jsonb), public.browser_sync_stop() from public, anon;
grant execute on function public.browser_sync_get(bigint), public.browser_sync_start(text), public.browser_sync_put(uuid, jsonb), public.browser_sync_stop() to authenticated;

notify pgrst, 'reload schema';
commit;
