-- 056: polls in posts.
-- A post can carry a poll with 2 to 4 choices. The post's text is the question.
-- Votes are private: people see only the counts and their own vote, never who voted for what.
-- Safe to run more than once.

create table if not exists public.post_polls (
  post_id bigint primary key references public.posts(id) on delete cascade,
  options text[] not null check (cardinality(options) between 2 and 4),
  ends_at timestamptz not null,
  created_at timestamptz not null default now()
);
alter table public.post_polls enable row level security;
-- No policies on purpose: polls are read through the feed and changed only by the functions below.

create table if not exists public.poll_votes (
  post_id bigint not null references public.post_polls(post_id) on delete cascade,
  profile_id uuid not null references public.profiles(id) on delete cascade,
  choice smallint not null check (choice between 0 and 3),
  created_at timestamptz not null default now(),
  primary key (post_id, profile_id)
);
alter table public.poll_votes enable row level security;
-- No policies: votes are private and go through vote_poll.
create index if not exists poll_votes_profile on public.poll_votes(profile_id);

-- Add a poll to your own post, right after posting it (within 15 minutes).
create or replace function public.add_poll(p_post bigint, p_options text[], p_days int default 1)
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
  if coalesce(cardinality(v_opts), 0) < 2 or cardinality(v_opts) > 4 then
    raise exception 'A poll needs 2 to 4 different choices';
  end if;
  if exists (select 1 from unnest(v_opts) o where char_length(o) > 80) then
    raise exception 'Each choice can be at most 80 characters';
  end if;
  insert into public.post_polls (post_id, options, ends_at)
  values (p_post, v_opts, now() + make_interval(days => least(greatest(coalesce(p_days, 1), 1), 7)));
end;
$$;
revoke execute on function public.add_poll(bigint, text[], int) from public, anon;
grant execute on function public.add_poll(bigint, text[], int) to authenticated;

-- What one person sees of a poll: the choices, the counts, their own vote, and whether it has ended.
-- Null when the post has no poll or they may not see the post.
create or replace function public.poll_view(p_post bigint)
returns jsonb language sql stable security definer set search_path = public as $$
  select jsonb_build_object(
    'options', to_jsonb(p.options),
    'counts', (select to_jsonb(array_agg(coalesce(c.n, 0) order by i))
                 from generate_series(0, cardinality(p.options) - 1) i
                 left join (select choice, count(*)::int n from public.poll_votes where post_id = p.post_id group by choice) c
                   on c.choice = i),
    'total', (select count(*)::int from public.poll_votes where post_id = p.post_id),
    'mine', (select choice from public.poll_votes where post_id = p.post_id and profile_id = public.me()),
    'ends_at', p.ends_at,
    'ended', p.ends_at <= now()
  )
  from public.post_polls p
  where p.post_id = p_post and public.can_see_post_as(public.me(), p_post);
$$;
revoke execute on function public.poll_view(bigint) from public, anon;
grant execute on function public.poll_view(bigint) to authenticated;

-- Vote, change your vote, or take it back (p_choice null). Returns the poll as you now see it.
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
    insert into public.poll_votes (post_id, profile_id, choice) values (p_post, v_me, p_choice)
    on conflict (post_id, profile_id) do update set choice = excluded.choice, created_at = now();
  end if;
  return public.poll_view(p_post);
end;
$$;
revoke execute on function public.vote_poll(bigint, int) from public, anon;
grant execute on function public.vote_poll(bigint, int) to authenticated;

-- The feed now carries each post's poll (null for posts without one).
create or replace function public.feed_posts_with_photos(
  p_tab text default 'for_you', p_before timestamptz default null, p_limit int default 20,
  p_author uuid default null, p_community uuid default null, p_post bigint default null,
  p_offset int default 0
)
returns jsonb language sql stable security invoker set search_path = public as $$
  select coalesce(jsonb_agg(
    (to_jsonb(f) - 'ordinality')
    || jsonb_build_object('additional_image_urls', p.additional_image_urls, 'bookmark_id', b.id,
                          'poll', public.poll_view(f.id))   -- null when the post has no poll (a quick key lookup)
    order by f.ordinality
  ), '[]'::jsonb)
  from public.feed_posts(p_tab, p_before, p_limit, p_author, p_community, p_post, p_offset) with ordinality f
  join public.posts p on p.id = f.id
  left join public.post_bookmarks b on b.post_id = f.id and b.profile_id = (select public.me());
$$;
