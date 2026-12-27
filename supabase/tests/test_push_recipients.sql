-- Simulate phones only in the disposable test database. No outbound sends.
\set ON_ERROR_STOP on
begin;
insert into auth.users(email,raw_user_meta_data)
select 'push169'||n||'@test',jsonb_build_object('username','push169'||n,'display_name','P '||n)
from generate_series(1,6) n;
select id as sender from public.profiles where username='push1691' \gset
select id as viewer from public.profiles where username='push1692' \gset
insert into public.chats(kind,name) values ('group','Push test') returning id as room \gset
insert into public.chat_members(chat_id,profile_id)
select :'room',id from public.profiles where username in
 ('push1691','push1692','push1693','push1694','push1695','push1696');
insert into public.messages(chat_id,sender_id,body)
values (:'room',:'sender','hello') returning id as msg \gset
update public.chat_members set muted_until=now()+interval '1 day'
where chat_id=:'room' and profile_id=(select id from public.profiles where username='push1693');
update public.chat_members set request_state='pending'
where chat_id=:'room' and profile_id=(select id from public.profiles where username='push1694');
create or replace function public.push_phones(p_profile uuid) returns jsonb
language sql stable security definer set search_path to 'public','pg_temp' as $$
  select case username when 'push1695' then '{"phones":[]}'::jsonb
    when 'push1696' then null::jsonb
    else '{"phones":["test-one","test-two"],"prefs":null}'::jsonb end
  from public.profiles where id=p_profile;
$$;
select test.ok((public.push_message_facts(:msg)->'people') =
  jsonb_build_array(jsonb_build_object('id',:'viewer'::uuid,'mentioned',false,
    'phones',jsonb_build_array('test-one','test-two'),'prefs',null)),
  'only the eligible recipient, with both devices and preferences');
update public.chat_members set muted_until=now()+interval '1 day'
where chat_id=:'room' and profile_id=:'viewer';
select test.ok(public.push_message_facts(:msg)->'people'='[]'::jsonb,'empty result when everyone is excluded');
select test.ok(has_function_privilege('service_role','public.push_message_facts(bigint)','execute')
   and not has_function_privilege('authenticated','public.push_message_facts(bigint)','execute')
   and not has_function_privilege('anon','public.push_message_facts(bigint)','execute'),
   'device results remain restricted to the push service');
rollback;
