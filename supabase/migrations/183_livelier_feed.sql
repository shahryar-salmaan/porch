-- 183: The feed feels more like people talking.
--
--   1. Every post in the feeds can bring one of its comments along ("peek"): by someone you follow first, then the one
--      people reacted to most, then the newest. Never your own, the post's author's, a bot's, or one by somebody you
--      couldn't see or have snoozed. When there is none: one person you follow who liked the post ("liked_by").
--      Comments and hearts are already open to everyone who sees the post, so nothing new becomes known.
--   2. "few_followed": you follow fewer than 15 people, so the app can offer some a little way down.
--
-- Which posts are shown, and in what order, stays as it was. Patches the function, so nothing else in it changes. Needs 167. Safe to run more than once.
begin;
set local lock_timeout = '1s';
do $patch$
declare
  src text := pg_get_functiondef('public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer)'::regprocedure);
  a text := $a$'gift_coins', coalesce(g.coins, 0))$a$;
  b text := $b$jsonb_build_object('ranked_at', vi.at,$b$;
  c text := $c$  left join public.post_gift_totals g on g.post_id = f.id$c$;
  d text := $d$  with viewer as materialized (select public.me() as id)$d$;
  x text;
begin
  if strpos(src, '(183)') > 0 then return; end if;
  foreach x in array array[a, b, c, d] loop
    if (length(src) - length(replace(src, x, ''))) / length(x) <> 1 then raise exception 'Unexpected feed_posts_with_photos definition. Review it before applying 183.'; end if;
  end loop;
  src := replace(src, a, a || $n$
    || case when pk.j is not null then jsonb_build_object('peek', pk.j) when lb.j is not null then jsonb_build_object('liked_by', lb.j) else '{}'::jsonb end$n$);
  src := replace(src, b, b || $n$ 'few_followed', (select count(*) from followed) < 15,$n$);
  src := replace(src, d, d || $n$,
  -- (183) worked out once, not once per comment
  followed as materialized (select w.followee as id from public.follows w where w.follower = (select id from viewer) and w.status = 'accepted'),
  shut as materialized (
    select case when k.blocker = (select id from viewer) then k.blocked else k.blocker end as id from public.blocks k where (select id from viewer) in (k.blocker, k.blocked)
    union select z.author from public.feed_snoozes z where z.viewer = (select id from viewer) and z.until > now()
    union select id from viewer)$n$);
  src := replace(src, c, $n$  -- (183) feeds and groups only: one comment to read under the post, or else who you follow that liked it
  left join lateral (
    select jsonb_build_object('id', t.id, 'author_id', w.id, 'username', w.username, 'name', w.display_name, 'avatar', w.avatar_url,
                              'text', left(regexp_replace(btrim(t.body), '\s+', ' ', 'g'), 140)) as j
      from public.comments t join public.profiles w on w.id = t.author_id
     where p_post is null and p_author is null and f.comment_count > 0 and t.post_id = f.id and t.reply_to is null and btrim(t.body) <> ''
       and t.author_id <> f.author_id and not w.is_bot and w.reach > 0 and not exists (select from shut where shut.id = t.author_id)
     order by exists (select from followed where followed.id = t.author_id) desc,
              (select count(*) from public.comment_reactions r where r.comment_id = t.id) desc, t.created_at desc limit 1) pk on true
  left join lateral (
    select jsonb_build_object('id', w.id, 'username', w.username, 'display_name', w.display_name) as j
      from public.likes l join followed on followed.id = l.user_id join public.profiles w on w.id = l.user_id
     where p_post is null and p_author is null and f.like_count > 0 and pk.j is null and l.post_id = f.id
       and l.user_id <> f.author_id and not w.is_bot and w.reach > 0 and not exists (select from shut where shut.id = l.user_id)
     order by l.created_at desc limit 1) lb on true
$n$ || c);
  execute src;
end $patch$;
-- Compiling this query first takes longer than running it: 90 ms more for every page.
alter function public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer) set jit = off;
revoke all on function public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer) from public, anon;
grant execute on function public.feed_posts_with_photos(text,timestamptz,integer,uuid,uuid,bigint,integer) to authenticated;
notify pgrst, 'reload schema';
commit;
