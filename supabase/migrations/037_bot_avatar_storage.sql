-- Public bot avatar images are separate from personal profile photo paths.
begin;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('bot-avatars', 'bot-avatars', true, 1048576, array['image/jpeg'])
on conflict (id) do nothing;

create or replace function public.can_manage_bot_avatar(p_name text)
returns boolean language sql stable security definer set search_path = pg_catalog, public as $$
  select case when p_name ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}[.]jpg$'
    then auth.uid() is not null
      and not public.is_banned()
      and public.my_bot(split_part(p_name, '/', 1)::uuid)
    else false end;
$$;
revoke all on function public.can_manage_bot_avatar(text) from public, anon;
grant execute on function public.can_manage_bot_avatar(text) to authenticated;

drop policy if exists "bot owner uploads avatar" on storage.objects;
create policy "bot owner uploads avatar" on storage.objects for insert to authenticated
  with check (bucket_id = 'bot-avatars' and public.can_manage_bot_avatar(name));

drop policy if exists "bot owner reads avatar objects" on storage.objects;
create policy "bot owner reads avatar objects" on storage.objects for select to authenticated
  using (bucket_id = 'bot-avatars' and public.can_manage_bot_avatar(name));

drop policy if exists "bot owner deletes avatar objects" on storage.objects;
create policy "bot owner deletes avatar objects" on storage.objects for delete to authenticated
  using (bucket_id = 'bot-avatars' and public.can_manage_bot_avatar(name));

commit;
