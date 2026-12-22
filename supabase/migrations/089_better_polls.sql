-- 089: better polls. Safe to run more than once.
--  * Up to 6 choices (was 4).
--  * "Pick several" polls: people may tick more than one choice.
--  * The author can end a poll early.
-- Votes stay private: only counts and your own choices are shown.

alter table public.post_polls add column if not exists multi boolean not null default false;
alter table public.post_polls drop constraint if exists post_polls_options_check;
alter table public.post_polls add constraint post_polls_options_check check (cardinality(options) between 2 and 6);
alter table public.poll_votes drop constraint if exists poll_votes_choice_check;
alter table public.poll_votes add constraint poll_votes_choice_check check (choice between 0 and 5);

-- one row per ticked choice (a single-choice poll still keeps one row per person)
do $$ begin
  if (select count(*) from pg_index i join pg_attribute a on a.attrelid = i.indrelid and a.attnum = any(i.indkey)
       where i.indexrelid = 'public.poll_votes_pkey'::regclass) = 2 then
    alter table public.poll_votes drop constraint poll_votes_pkey;
    alter table public.poll_votes add constraint poll_votes_pkey primary key (post_id, profile_id, choice);
  end if;
end $$;

drop function if exists public.add_poll(bigint, text[], int);
create or replace function public.add_poll(p_post bigint, p_options text[], p_days int default 1, p_multi boolean default false)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_author uuid; v_created timestamptz; v_opts text[];
begin
  select author_id, created_at into v_author, v_created from public.posts where id = p_post;
  if v_author is null or not public.owns(v_author) then raise exception 'Post not found'; end if;
  if v_created < now() - interval '15 minutes' then raise exception 'A poll can only be added when posting'; end if;
  if exists (select 1 from public.post_polls where post_id = p_post) then raise exception 'This post already has a poll'; end if;
  select array_agg(o order by n) into v_opts
    from (select distinct on (lower(btrim(x))) btrim(x) as o, n
            from unnest(p_options) with ordinality u(x, n)
           where btrim(coalesce(x, '')) <> ''
           order by lower(btrim(x)), n) d;
  if coalesce(cardinality(v_opts), 0) < 2 or cardinality(v_opts) > 6 then
    raise exception 'A poll needs 2 to 6 different choices';
  end if;
  if exists (select 1 from unnest(v_opts) o where char_length(o) > 80) then
    raise exception 'Each choice can be at most 80 characters';
  end if;
  insert into public.post_polls (post_id, options, ends_at, multi)
  values (p_post, v_opts, now() + make_interval(days => least(greatest(coalesce(p_days, 1), 1), 7)), coalesce(p_multi, false));
end;
$$;
revoke execute on function public.add_poll(bigint, text[], int, boolean) from public, anon;
grant execute on function public.add_poll(bigint, text[], int, boolean) to authenticated;

-- 'mine' stays the first choice (older apps read it); 'mine_all' lists every ticked choice.
-- 'total' counts people, not ticks.
create or replace function public.poll_view(p_post bigint)
returns jsonb language sql stable security definer set search_path = public as $$
  select jsonb_build_object(
    'options', to_jsonb(p.options),
    'counts', (select to_jsonb(array_agg(coalesce(c.n, 0) order by i))
                 from generate_series(0, cardinality(p.options) - 1) i
                 left join (select choice, count(*)::int n from public.poll_votes where post_id = p.post_id group by choice) c
                   on c.choice = i),
    'total', (select count(distinct profile_id)::int from public.poll_votes where post_id = p.post_id),
    'mine', (select min(choice) from public.poll_votes where post_id = p.post_id and profile_id = public.me()),
    'mine_all', coalesce((select to_jsonb(array_agg(choice order by choice)) from public.poll_votes
                           where post_id = p.post_id and profile_id = public.me()), '[]'::jsonb),
    'multi', p.multi,
    'ends_at', p.ends_at,
    'ended', p.ends_at <= now(),
    'is_author', (select public.owns(author_id) from public.posts where id = p.post_id)
  )
  from public.post_polls p
  where p.post_id = p_post and public.can_see_post_as(public.me(), p_post);
$$;
revoke execute on function public.poll_view(bigint) from public, anon;
grant execute on function public.poll_view(bigint) to authenticated;

-- Single-choice: vote, change, or take back (null). Pick-several: tap a choice to tick or untick it;
-- null takes back all your ticks.
create or replace function public.vote_poll(p_post bigint, p_choice int)
returns jsonb language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_poll public.post_polls;
begin
  if v_me is null or public.is_banned() then raise exception 'Not allowed'; end if;
  select * into v_poll from public.post_polls where post_id = p_post;
  if v_poll.post_id is null or not public.can_see_post_as(v_me, p_post) then raise exception 'Post not found'; end if;
  if v_poll.ends_at <= now() then raise exception 'This poll has ended'; end if;
  if p_choice is null then
    delete from public.poll_votes where post_id = p_post and profile_id = v_me;
  else
    if p_choice < 0 or p_choice >= cardinality(v_poll.options) then raise exception 'Not a choice in this poll'; end if;
    if v_poll.multi then
      delete from public.poll_votes where post_id = p_post and profile_id = v_me and choice = p_choice;
      if not found then
        insert into public.poll_votes (post_id, profile_id, choice) values (p_post, v_me, p_choice);
      end if;
    else
      delete from public.poll_votes where post_id = p_post and profile_id = v_me and choice <> p_choice;
      insert into public.poll_votes (post_id, profile_id, choice) values (p_post, v_me, p_choice)
      on conflict do nothing;
    end if;
  end if;
  return public.poll_view(p_post);
end;
$$;
revoke execute on function public.vote_poll(bigint, int) from public, anon;
grant execute on function public.vote_poll(bigint, int) to authenticated;

-- The author ends the poll now; results stay.
create or replace function public.end_poll(p_post bigint)
returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from public.posts where id = p_post and public.owns(author_id)) then raise exception 'not_allowed'; end if;
  update public.post_polls set ends_at = least(ends_at, now()) where post_id = p_post;
  return public.poll_view(p_post);
end;
$$;
revoke execute on function public.end_poll(bigint) from public, anon;
grant execute on function public.end_poll(bigint) to authenticated;
