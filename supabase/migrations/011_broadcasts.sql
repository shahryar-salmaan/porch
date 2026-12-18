-- 011: staff can send one message to everyone ("broadcast").
-- Safe to run more than once.
--
-- A broadcast lands in every person's notifications (one per account, on their
-- main profile) and, through the push webhook, on their phone. Only the owner
-- and admins can send one, at most one every 10 minutes, and each is written to
-- the audit log. People who turned off "account" notifications in their push
-- settings still see it in the app, without a phone alert.

create table if not exists public.broadcasts (
  id          bigint generated always as identity primary key,
  title       text not null check (char_length(trim(title)) between 1 and 80),
  body        text not null check (char_length(trim(body)) between 1 and 500),
  link        text check (link is null or (link ~ '^https://' and char_length(link) <= 300)),
  sent_by     uuid references public.profiles (id) on delete set null,
  recipients  int not null default 0,
  created_at  timestamptz not null default now()
);
alter table public.broadcasts enable row level security;
-- They go to everyone anyway, so anyone signed in may read them.
drop policy if exists "everyone signed in reads broadcasts" on public.broadcasts;
create policy "everyone signed in reads broadcasts" on public.broadcasts for select to authenticated using (true);
revoke insert, update, delete on public.broadcasts from anon, authenticated;
grant select on public.broadcasts to authenticated;

alter table public.notifications add column if not exists broadcast_id bigint
  references public.broadcasts (id) on delete cascade;

alter table public.notifications drop constraint if exists notifications_kind_check;
alter table public.notifications add constraint notifications_kind_check
  check (kind in ('like', 'comment', 'repost', 'friend_request', 'friend_accept', 'mention', 'verified',
                  'verify_declined', 'follow', 'relationship', 'group_approved', 'page_admin', 'tag', 'tag_request',
                  'broadcast'));

create or replace function public.send_broadcast(p_title text, p_body text, p_link text default null)
returns int language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_title text := trim(coalesce(p_title, ''));
  v_body text := trim(coalesce(p_body, ''));
  v_link text := nullif(trim(coalesce(p_link, '')), '');
  v_id bigint;
  v_n int;
begin
  if v_me is null or public.staff_rank(public.staff_role()) < 3 then raise exception 'not_allowed'; end if;
  if char_length(v_title) not between 1 and 80 or char_length(v_body) not between 1 and 500 then
    raise exception 'bad_broadcast';
  end if;
  if v_link is not null and (v_link !~ '^https://' or char_length(v_link) > 300) then raise exception 'bad_link'; end if;
  if exists (select 1 from public.broadcasts where created_at > now() - interval '10 minutes') then
    raise exception 'broadcast_too_soon';
  end if;

  insert into public.broadcasts (title, body, link, sent_by) values (v_title, v_body, v_link, v_me)
  returning id into v_id;

  -- One per account: its main profile. No pages, no bots, nobody banned right now.
  insert into public.notifications (user_id, actor_id, kind, broadcast_id)
  select po.profile_id, v_me, 'broadcast', v_id
    from public.profile_owners po
    join public.profiles p on p.id = po.profile_id
   where po.is_main and not p.is_bot and not p.is_page
     and not exists (select 1 from public.banned_accounts b
                      where b.owner_id = po.owner_id and (b.until is null or b.until > now()));
  get diagnostics v_n = row_count;

  update public.broadcasts set recipients = v_n where id = v_id;
  perform public.audit('broadcast.sent', null,
    jsonb_build_object('title', v_title, 'body', left(v_body, 300), 'recipients', v_n));
  return v_n;
end;
$$;

-- Recent broadcasts for the staff dashboard.
create or replace function public.admin_broadcasts(p_limit int default 20)
returns table (id bigint, title text, body text, link text, recipients int, created_at timestamptz,
               sent_by_username text, read_count bigint)
language plpgsql stable security definer set search_path = public as $$
begin
  if public.staff_rank(public.staff_role()) < 3 then raise exception 'not_allowed'; end if;
  return query
    select b.id, b.title, b.body, b.link, b.recipients, b.created_at, p.username,
           (select count(*) from public.notifications n where n.broadcast_id = b.id and n.read)
      from public.broadcasts b
      left join public.profiles p on p.id = b.sent_by
     order by b.created_at desc
     limit least(greatest(coalesce(p_limit, 20), 1), 100);
end;
$$;

revoke execute on function public.send_broadcast(text, text, text), public.admin_broadcasts(int) from public, anon;
grant execute on function public.send_broadcast(text, text, text), public.admin_broadcasts(int) to authenticated;
