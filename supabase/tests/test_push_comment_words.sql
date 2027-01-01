-- Update 185: what a comment says, for the phone notification about it.
\set ON_ERROR_STOP on
begin;
do $$
declare a uuid; b uuid; p bigint; n record; w text;
begin
  select id into a from public.profiles where not is_bot order by id limit 1;
  select id into b from public.profiles where not is_bot and id <> a and not public.blocked_either(a, id) order by id limit 1;
  insert into public.posts (author_id, body) values (a, 'the river') returning id into p;
  insert into public.comments (post_id, author_id, body) values (p, b, 'Nice light!');
  select * into n from public.notifications where user_id = a and actor_id = b and post_id = p and kind = 'comment';
  assert n.id is not null, 'no notification';
  assert public.push_comment_words(a, b, p, n.created_at) = 'Nice light!', 'the words, found by the same time';
  assert public.push_comment_words(a, b, p, n.created_at + interval '1 microsecond') is null, 'another time is another comment';
  insert into public.muted_words (owner_id, word) values (a, 'light');
  assert public.push_comment_words(a, b, p, n.created_at) is null, 'never a muted word';
  assert not has_function_privilege('authenticated', 'public.push_comment_words(uuid,uuid,bigint,timestamptz)', 'execute'), 'server only';
  assert not has_function_privilege('anon', 'public.push_comment_words(uuid,uuid,bigint,timestamptz)', 'execute'), 'server only';
  assert has_function_privilege('service_role', 'public.push_comment_words(uuid,uuid,bigint,timestamptz)', 'execute'), 'the push function';
end $$;
rollback;
