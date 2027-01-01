-- 185: a phone notification about a comment says what the comment says. Before, "Rafi commented on your post" showed the
-- start of your own post, so you had to open it to know whether there was something to answer.
-- A comment and its notification are saved in one step, so they carry the very same time: never a guess.
-- For the push function only. Safe to run again.
begin;

create or replace function public.push_comment_words(p_user uuid, p_actor uuid, p_post bigint, p_at timestamptz)
returns text language sql stable security definer set search_path = public as $$
  select left(c.body, 300) from public.comments c
   where c.created_at = p_at and c.post_id = p_post and c.author_id = p_actor
     and not public.blocked_either(p_user, p_actor)
     -- a word they muted: then the notification stays as it was, without the words
     and not exists (select 1 from public.muted_words m where m.owner_id = p_user and position(m.word in lower(c.body)) > 0)
   limit 1
$$;
revoke all on function public.push_comment_words(uuid, uuid, bigint, timestamptz) from public, anon, authenticated;
grant execute on function public.push_comment_words(uuid, uuid, bigint, timestamptz) to service_role;

commit;
notify pgrst, 'reload schema';
