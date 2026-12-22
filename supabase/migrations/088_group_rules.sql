-- 088: deeper groups. Safe to run more than once.
--  * Group rules, shown on the group's page (admins write them).
--  * A question for people asking to join a private group; their answer is
--    seen only by them and the group's admins and moderators.

alter table public.communities add column if not exists rules text not null default '';
alter table public.communities add column if not exists join_question text not null default '';
do $$ begin
  alter table public.communities add constraint communities_rules_len check (char_length(rules) <= 2000);
exception when duplicate_object then null; end $$;
do $$ begin
  alter table public.communities add constraint communities_question_len check (char_length(join_question) <= 200);
exception when duplicate_object then null; end $$;

create table if not exists public.community_join_answers (
  community_id uuid not null references public.communities (id) on delete cascade,
  profile_id   uuid not null references public.profiles (id) on delete cascade,
  answer       text not null check (char_length(answer) between 1 and 500),
  created_at   timestamptz not null default now(),
  primary key (community_id, profile_id)
);
alter table public.community_join_answers enable row level security;
drop policy if exists "join answers: yours or the group's moderators" on public.community_join_answers;
create policy "join answers: yours or the group's moderators" on public.community_join_answers for select to authenticated
  using (public.owns(profile_id) or coalesce(public.community_role(community_id), '') in ('admin', 'moderator'));
revoke all on public.community_join_answers from anon;
revoke insert, update, delete on public.community_join_answers from authenticated;
grant select on public.community_join_answers to authenticated;

-- Admins set the rules and the joining question.
create or replace function public.set_group_rules(p_id uuid, p_rules text, p_question text)
returns void language plpgsql security definer set search_path = public as $$
begin
  if public.community_role(p_id) is distinct from 'admin' or public.is_banned() then raise exception 'group admins only'; end if;
  update public.communities
     set rules = left(trim(coalesce(p_rules, '')), 2000),
         join_question = left(trim(coalesce(p_question, '')), 200)
   where id = p_id;
end;
$$;
revoke execute on function public.set_group_rules(uuid, text, text) from public, anon;
grant execute on function public.set_group_rules(uuid, text, text) to authenticated;

-- Ask to join with an answer to the group's question (public groups: the answer is ignored).
create or replace function public.join_community_with_answer(p_id uuid, p_answer text)
returns text language plpgsql security definer set search_path = public as $$
declare
  v_status text := public.join_community(p_id);
  v_answer text := left(trim(coalesce(p_answer, '')), 500);
begin
  if v_status = 'requested' and v_answer <> '' then
    insert into public.community_join_answers (community_id, profile_id, answer)
    values (p_id, public.me(), v_answer)
    on conflict (community_id, profile_id) do update set answer = excluded.answer, created_at = now();
  end if;
  return v_status;
end;
$$;
revoke execute on function public.join_community_with_answer(uuid, text) from public, anon;
grant execute on function public.join_community_with_answer(uuid, text) to authenticated;

-- The answer is only needed while the request waits: drop it once approved, declined or withdrawn.
create or replace function public.community_answer_cleanup()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if tg_op = 'DELETE' or new.status = 'member' then
    delete from public.community_join_answers where community_id = old.community_id and profile_id = old.profile_id;
  end if;
  return null;
end;
$$;
revoke execute on function public.community_answer_cleanup() from public, anon, authenticated;
drop trigger if exists community_answer_cleanup on public.community_members;
create trigger community_answer_cleanup after update of status or delete on public.community_members
  for each row execute function public.community_answer_cleanup();
