-- 083: edit history for posts. Each time a post's text changes, the earlier text is kept, so
-- anyone who can see the post can tap "Edited" and see what it said before (like Facebook).
-- Only the server writes history; nobody can change or delete it (it goes when the post goes).
-- Safe to run more than once.

create table if not exists public.post_edits (
  id bigserial primary key,
  post_id bigint not null references public.posts(id) on delete cascade,
  body text,
  replaced_at timestamptz not null default now()
);
create index if not exists post_edits_post_idx on public.post_edits (post_id, id desc);

alter table public.post_edits enable row level security;
drop policy if exists "see history of posts you can see" on public.post_edits;
create policy "see history of posts you can see" on public.post_edits for select to authenticated
  using (public.can_see_post(post_id));
revoke all on public.post_edits from public, anon, authenticated;
grant select on public.post_edits to authenticated;
revoke all on sequence public.post_edits_id_seq from public, anon, authenticated;

-- Keeps the text a post had before each edit (at most the last 20 versions).
create or replace function public.posts_keep_edit()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.body is distinct from old.body then
    insert into public.post_edits (post_id, body) values (old.id, old.body);
    delete from public.post_edits e where e.post_id = old.id
      and e.id not in (select id from public.post_edits where post_id = old.id order by id desc limit 20);
  end if;
  return null;
end;
$$;
revoke execute on function public.posts_keep_edit() from public, anon, authenticated;
drop trigger if exists posts_keep_edit on public.posts;
create trigger posts_keep_edit after update of body on public.posts
  for each row execute function public.posts_keep_edit();
