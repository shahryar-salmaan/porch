-- Local seeded test database only. Measure the same empty poll twice per size.
begin;
select id as who from auth.users where email='bob@test' \gset
select set_config('request.jwt.claim.sub', :'who', true) is not null;
set local role authenticated;
select public.create_bot('plansamplebot','Sample') as made \gset
select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
select public.bot_updates(:'k')->>'next' as cur \gset
select public.bot_updates(:'k', :'cur')->>'next' as cur \gset
\echo quiet
explain (analyze, buffers) select public.bot_updates(:'k', :'cur');
reset role;
with rooms as (
  insert into public.chats(kind,name) select 'group', 'Fixture '||i from generate_series(1,100) i returning id
)
insert into public.chat_members(chat_id,profile_id) select id, :'bot' from rooms;
analyze public.chat_members;
set local role authenticated;
select public.bot_updates(:'k')->>'next' as cur \gset
select public.bot_updates(:'k', :'cur')->>'next' as cur \gset
\echo many
explain (analyze, buffers) select public.bot_updates(:'k', :'cur');
rollback;
