-- Independent of audio calls. No message bodies or post contents are copied.
begin;
set local lock_timeout = '2s';

create table if not exists public.profile_pins (
  profile_id uuid primary key references public.profiles on delete cascade,
  post_id bigint not null references public.posts on delete cascade
);
create table if not exists public.comment_pins (
  post_id bigint primary key references public.posts on delete cascade,
  comment_id bigint not null references public.comments on delete cascade
);
create table if not exists public.message_pins (
  chat_id uuid primary key references public.chats on delete cascade,
  message_id bigint not null references public.messages on delete cascade
);
create index if not exists pin_by_post on public.profile_pins(post_id);
create index if not exists pin_by_comment on public.comment_pins(comment_id);
create index if not exists pin_by_message on public.message_pins(message_id);
alter table public.profile_pins enable row level security;
alter table public.comment_pins enable row level security;
alter table public.message_pins enable row level security;
revoke all on public.profile_pins, public.comment_pins, public.message_pins from public, anon, authenticated;
grant select on public.profile_pins, public.comment_pins, public.message_pins to authenticated;
drop policy if exists visible_pin on public.profile_pins;
create policy visible_pin on public.profile_pins for select to authenticated using (
  exists (select from public.posts p where p.id = post_id and not p.hidden_from_profile and p.community_id is null)
);
drop policy if exists visible_pin on public.comment_pins;
create policy visible_pin on public.comment_pins for select to authenticated using (
  exists (select from public.comments c where c.id = comment_id and c.post_id = comment_pins.post_id)
);
drop policy if exists visible_pin on public.message_pins;
create policy visible_pin on public.message_pins for select to authenticated using (
  exists (select from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id
    where m.id = message_id and m.chat_id = message_pins.chat_id and cm.profile_id = (select public.me())
      and m.id > coalesce(cm.cleared_id,0) and m.deleted_at is null and m.expires_at is null)
);

create or replace function public.set_pin(p_kind text, p_id bigint, p_pin boolean)
returns void language plpgsql security definer set search_path = public as $$
declare
  viewer uuid := public.me();
  parent bigint;
  room uuid;
begin
  if viewer is null or public.is_banned() or p_pin is null then raise exception 'not_allowed'; end if;
  if p_kind = 'post' then
    if not exists (select from public.posts where id = p_id and author_id = viewer
          and community_id is null and not hidden_from_profile) then raise exception 'not_allowed'; end if;
    if p_pin then
      insert into public.profile_pins values (viewer,p_id)
        on conflict(profile_id) do update set post_id = excluded.post_id;
    else
      delete from public.profile_pins where profile_id = viewer and post_id = p_id;
    end if;
  elsif p_kind = 'comment' then
    select c.post_id into parent from public.comments c join public.posts p on p.id = c.post_id
      where c.id = p_id and p.author_id = viewer and c.reply_to is null
        and not public.blocked_either(viewer,c.author_id);
    if parent is null then raise exception 'not_allowed'; end if;
    if p_pin then
      insert into public.comment_pins values (parent,p_id)
        on conflict(post_id) do update set comment_id = excluded.comment_id;
    else
      delete from public.comment_pins where post_id = parent and comment_id = p_id;
    end if;
  elsif p_kind = 'message' then
    select m.chat_id into room from public.messages m join public.chat_members cm on cm.chat_id = m.chat_id
      join public.chats ch on ch.id = m.chat_id
      where m.id = p_id and cm.profile_id = viewer and m.id > coalesce(cm.cleared_id,0)
        and m.kind <> 'system' and m.deleted_at is null and m.expires_at is null
        and (ch.kind = 'direct' or public.is_group_admin(ch.id));
    if room is null or not public.can_send(room,viewer)
       or exists (select from public.chat_members where chat_id = room and request_state <> 'open')
      then raise exception 'not_allowed'; end if;
    if p_pin then
      insert into public.message_pins values (room,p_id)
        on conflict(chat_id) do update set message_id = excluded.message_id;
    else
      delete from public.message_pins where chat_id = room and message_id = p_id;
    end if;
  else raise exception 'not_allowed';
  end if;
end $$;
revoke all on function public.set_pin(text,bigint,boolean) from public, anon;
grant execute on function public.set_pin(text,bigint,boolean) to authenticated;

create table if not exists public.hidden_badges (
  profile_id uuid references public.profiles on delete cascade,
  badge_key text references public.badges(key) on delete cascade,
  primary key (profile_id,badge_key)
);
alter table public.hidden_badges enable row level security;
revoke all on public.hidden_badges from public, anon, authenticated;
grant select, insert, delete on public.hidden_badges to authenticated;
drop policy if exists own_display on public.hidden_badges;
create policy own_display on public.hidden_badges for all to authenticated
  using (profile_id = (select public.me())) with check (profile_id = (select public.me()));

-- Keep the 023 eligibility rules separate from display preferences.
create or replace view public.earned_profile_badges as
select
  p.id,
  array_remove(array[
    case when p.is_founder then 'founder' end,
    case when r.join_rank <= 100 then 'early_supporter' end,   -- main profiles only
    case when o.is_main and exists (select 1 from public.bots b where b.owner_id = o.owner_id
                                     and (b.can_post = 'yes' or b.can_read = 'yes')) then 'bot_developer' end
  ], null) || coalesce((select array_agg(a.badge_key order by a.created_at) from public.badge_awards a
                         where a.profile_id = p.id
                           -- given by hand to someone who already has it automatically: show it once
                           and not (a.badge_key = 'early_supporter' and coalesce(r.join_rank <= 100, false))), '{}') as badges
from public.profiles p
left join public.profile_owners o on o.profile_id = p.id
left join (select pr.id, row_number() over (order by pr.created_at) as join_rank
             from public.profiles pr
             join public.profile_owners po on po.profile_id = pr.id and po.is_main) r on r.id = p.id;
revoke all on public.earned_profile_badges from public, anon, authenticated;
create or replace view public.profile_badges as
select e.id, array(select k from unnest(e.badges) as k where not exists
    (select from public.hidden_badges h where h.profile_id = e.id and h.badge_key = k)) as badges
from public.earned_profile_badges e;
revoke all on public.profile_badges from public, anon;
grant select on public.profile_badges to authenticated;

create or replace function public.earned_badges(p_profile uuid)
returns text[] language sql stable security definer set search_path = public as $$
  select badges from public.earned_profile_badges where id = p_profile
    and (p_profile = public.me() or public.has_perm('badges.manage'));
$$;
revoke all on function public.earned_badges(uuid) from public, anon;
grant execute on function public.earned_badges(uuid) to authenticated;
commit;
