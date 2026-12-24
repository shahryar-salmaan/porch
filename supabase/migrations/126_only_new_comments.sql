-- "New comments since you saw this" (For You) only for comments you really haven't seen. Safe to run more than once.
--
-- When the feed loaded again at the moment the phone reported "just saw this post", any comment of the last
-- 12 hours counted as new, also ones you had read or answered. Now it counts from the last time you saw the post
-- before this visit, and writing a comment yourself means you saw everything written before it.
-- Changes two spots in feed_posts (124) and one in feed_posts_with_photos (112); everything else stays as it is.
do $fix$
declare
  d text;
  procedure_missing constant text := 'feed function is not the expected version: nothing was changed';
  since constant text := 'case when mv.last_seen >= (select at from visit) then case when mv.prev_seen < (select at from visit) then mv.prev_seen else mv.first_seen end else mv.last_seen end';
  a text; b text;
begin
  d := pg_get_functiondef('public.feed_posts(text,timestamptz,int,uuid,uuid,bigint,int)'::regprocedure);
  if position('(126)' in d) = 0 then
    a := '(mv.last_seen < (select at from visit) - interval ''12 hours'' or mv.last_seen >= (select at from visit)) and mv.views < 4 as rested';
    b := 'c.created_at > least(mv.last_seen, (select at from visit) - interval ''12 hours'')';
    if position(a in d) = 0 or position(b in d) = 0 then raise exception '%', procedure_missing; end if;
    d := replace(d, a, '/* (126) */ ' || since || ' < (select at from visit) - interval ''12 hours'' and mv.views < 4 as rested');
    d := replace(d, b, 'c.created_at > greatest(' || since || ', (select max(o.created_at) from public.comments o'
      || ' where o.post_id = b.id and o.author_id = (select id from me) and o.created_at < (select at from visit)))');
    execute d;
  end if;

  d := pg_get_functiondef('public.feed_posts_with_photos(text,timestamptz,int,uuid,uuid,bigint,int)'::regprocedure);
  if position('(126)' in d) = 0 then
    a := 'c.created_at > least(v.last_seen, vi.at - interval ''12 hours'')';
    if position(a in d) = 0 then raise exception '%', procedure_missing; end if;
    d := replace(d, a, '/* (126) */ c.created_at < vi.at and c.created_at > greatest('
      || 'case when v.last_seen >= vi.at then case when v.prev_seen < vi.at then v.prev_seen else v.first_seen end else v.last_seen end,'
      || ' (select max(o.created_at) from public.comments o where o.post_id = v.post_id and o.author_id = v.profile_id))');
    execute d;
  end if;
end;
$fix$;

notify pgrst, 'reload schema';
