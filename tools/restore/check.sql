-- Does the copy work like Porch? Changes nothing, prints no names or words. Stops at the first thing that is wrong.
\set ON_ERROR_STOP on
\pset tuples_only on
\pset format unaligned
do $$ declare n int; begin
  select count(*) into n from pg_class c join pg_namespace s on s.oid = c.relnamespace where s.nspname = 'public' and relkind in ('r', 'p') and not relrowsecurity;
  if n > 0 then raise exception '% tables came back without their privacy rules', n; end if;
  select count(*) into n from pg_index where not indisvalid;
  if n > 0 then raise exception '% indexes are broken', n; end if;
  select count(*) into n from cron.job where jobname like 'porch-%';
  if n <> 7 then raise exception '% clock jobs instead of 7', n; end if;
  select count(*) into n from public.profile_owners o left join auth.users u on u.id = o.owner_id where u.id is null;
  if n > 0 then raise exception '% profiles lost their account', n; end if;
  if not exists (select from auth.users where encrypted_password <> '') then raise exception 'nobody could sign in: no passwords'; end if;
end $$;

-- open it the way the app does, as the person with the most chats
select o.owner_id as person, o.profile_id as profile from public.profile_owners o
  where o.is_main order by (select count(*) from public.chat_members m where m.profile_id = o.profile_id) desc, o.profile_id limit 1 \gset
select count(*) as all_messages from public.messages \gset
begin;
set local role authenticated;
select set_config('request.jwt.claims', json_build_object('sub', :'person', 'role', 'authenticated')::text, true) is null as x \gset
select set_config('request.jwt.claim.sub', :'person', true) is null as x \gset
select public.me() = :'profile' as right_person, (select count(*) from public.my_chats()) as chats,
  (select count(*) from public.feed_posts_with_photos('for_you', 'infinity', 20)) as posts,
  (select count(*) from public.messages) as seen \gset
rollback;
select set_config('check.r', concat_ws(',', :'right_person', :chats > 0, :posts > 0, :seen > 0 and :seen <= :all_messages), false) is null as x \gset
do $$ begin
  if current_setting('check.r') not like '%,t,t,t' or split_part(current_setting('check.r'), ',', 1) = '' then
    raise exception 'the app would not work (right person, chats, posts, messages: %)', current_setting('check.r'); end if;
end $$;

-- and somebody who is not signed in gets nothing
begin;
set local role anon;
do $$ begin
  perform 1 from public.messages limit 1;
  raise exception 'private messages are open to everyone' using errcode = 'XX000';
exception when insufficient_privilege then null; end $$;
rollback;
