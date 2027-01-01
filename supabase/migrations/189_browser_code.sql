-- 189: the Browser's lock opens with six digits instead of a long password (the owner's wish, 1 Jan 2027).
-- Six digits are quick to try out, so the lock itself is no longer handed to whoever is signed in: first the phone shows
-- that it knows the code (p_proof, made from it, never the code itself), and after five wrong ones it has to wait an
-- hour. Who still has a long password keeps it until they choose a code. Safe to run more than once.
begin;

alter table public.browser_keys add column if not exists proof text;          -- sha256 of what the phone shows; null: a long password
alter table public.browser_keys add column if not exists wrong integer not null default 0;
alter table public.browser_keys add column if not exists wait_until timestamptz;

-- What somebody signed in may see of a lock: with a code only how the code is stretched, never the locked key.
create or replace function porch_private.browser_lock_shown(k public.browser_keys)
returns text language sql immutable set search_path = public, pg_temp as $$
  select case when k.proof is null then k.lock else split_part(k.lock, '.', 1) || '.' || split_part(k.lock, '.', 2) || '.' || split_part(k.lock, '.', 3) end
$$;
revoke all on function porch_private.browser_lock_shown(public.browser_keys) from public, anon, authenticated;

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
  return jsonb_build_object('on', true, 'key', k.id, 'lock', porch_private.browser_lock_shown(k), 'items', got, 'more', more);
end $$;

-- Older apps start it with a long password.
create or replace function public.browser_sync_start(p_lock text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me(); k public.browser_keys;
begin
  if public.rule('browser.sync_mb') = 0 then raise exception 'not allowed'; end if;
  insert into public.browser_keys (profile_id, lock) values (v, p_lock) on conflict (profile_id) do nothing;
  select * into k from public.browser_keys where profile_id = v;
  return jsonb_build_object('key', k.id, 'lock', porch_private.browser_lock_shown(k));
end $$;

create or replace function porch_private.browser_code_ok(p_lock text, p_proof text)
returns void language plpgsql immutable set search_path = public, pg_temp as $$
begin
  if p_lock !~ '^2\.[0-9]{6,7}\.[A-Za-z0-9+/=]{20,40}\.[A-Za-z0-9+/=]{60,200}$' or p_proof !~ '^[A-Za-z0-9+/=]{40,60}$' then raise exception 'not a lock'; end if;
end $$;
revoke all on function porch_private.browser_code_ok(text, text) from public, anon, authenticated;

-- Starts it with a code. When another phone was first, that one's key stands ("mine" is false).
create or replace function public.browser_code_start(p_lock text, p_proof text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me(); k public.browser_keys;
begin
  if public.rule('browser.sync_mb') = 0 then raise exception 'not allowed'; end if;
  perform porch_private.browser_code_ok(p_lock, p_proof);
  insert into public.browser_keys (profile_id, lock, proof) values (v, p_lock, encode(sha256(convert_to(p_proof, 'utf8')), 'hex')) on conflict (profile_id) do nothing;
  select * into k from public.browser_keys where profile_id = v;
  return jsonb_build_object('key', k.id, 'lock', porch_private.browser_lock_shown(k), 'mine', k.lock = p_lock);
end $$;

-- The lock, for a phone that knows the code. A wrong one is counted, so it answers instead of raising an error.
create or replace function public.browser_code_open(p_proof text)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me(); k public.browser_keys;
begin
  select * into k from public.browser_keys where profile_id = v and proof is not null for update;
  if k.id is null then return jsonb_build_object('gone', true); end if;
  if k.wait_until > now() then return jsonb_build_object('wait', ceil(extract(epoch from k.wait_until - now()) / 60)::int); end if;
  if k.proof = encode(sha256(convert_to(coalesce(p_proof, ''), 'utf8')), 'hex') then
    update public.browser_keys set wrong = 0, wait_until = null where profile_id = v;
    return jsonb_build_object('key', k.id, 'lock', k.lock);
  end if;
  update public.browser_keys set wrong = k.wrong + 1, wait_until = case when (k.wrong + 1) % 5 = 0 then now() + interval '1 hour' end where profile_id = v;
  if (k.wrong + 1) % 5 = 0 then return jsonb_build_object('wait', 60); end if;
  return jsonb_build_object('left', 5 - (k.wrong + 1) % 5);
end $$;

-- Another code, or a code instead of a long password: the key inside stays the same, so nothing else changes.
create or replace function public.browser_code_change(p_key uuid, p_lock text, p_proof text)
returns boolean language plpgsql security definer set search_path = public, pg_temp as $$
declare v uuid := porch_private.browser_me();
begin
  perform porch_private.browser_code_ok(p_lock, p_proof);
  update public.browser_keys set lock = p_lock, proof = encode(sha256(convert_to(p_proof, 'utf8')), 'hex'), wrong = 0, wait_until = null where profile_id = v and id = p_key;
  return found;
end $$;

revoke all on function public.browser_sync_get(bigint), public.browser_sync_start(text), public.browser_code_start(text, text), public.browser_code_open(text), public.browser_code_change(uuid, text, text) from public, anon;
grant execute on function public.browser_sync_get(bigint), public.browser_sync_start(text), public.browser_code_start(text, text), public.browser_code_open(text), public.browser_code_change(uuid, text, text) to authenticated;

notify pgrst, 'reload schema';
commit;
