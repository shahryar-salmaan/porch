begin;
insert into auth.users(email, raw_user_meta_data)
values ('audio_alpha@test', '{"username":"audioalpha"}') returning id as alpha \gset
insert into auth.users(email, raw_user_meta_data)
values ('audio_beta@test', '{"username":"audiobeta"}') returning id as beta \gset
insert into auth.users(email, raw_user_meta_data)
values ('audio_gamma@test', '{"username":"audiogamma"}') returning id as gamma \gset
insert into auth.users(email, raw_user_meta_data)
values ('audio_friend@test', '{"username":"audiofriend"}') returning id as friend \gset
insert into auth.users(email, raw_user_meta_data)
values ('audio_other@test', '{"username":"audioother"}') returning id as outsider \gset
select id as p_alpha from public.profiles where username = 'audioalpha' \gset
select id as p_beta from public.profiles where username = 'audiobeta' \gset
select id as p_gamma from public.profiles where username = 'audiogamma' \gset
select id as p_friend from public.profiles where username = 'audiofriend' \gset
select id as p_outsider from public.profiles where username = 'audioother' \gset

set role authenticated;
select set_config('request.jwt.claim.sub', :'alpha', false);
select public.start_direct_chat(:'p_beta') as direct \gset
insert into public.messages(chat_id,sender_id,body) values (:'direct',public.me(),'Open chat first');
select test.expect_error(format('select public.start_audio_call(%L,array[%L::uuid])', :'direct', :'p_beta'), 'call_unavailable');
select public.send_friend_request(:'p_friend');

select set_config('request.jwt.claim.sub', :'friend', false);
select public.send_friend_request(:'p_alpha');

select set_config('request.jwt.claim.sub', :'beta', false);
select public.answer_chat_request(:'direct', true);
select public.set_chat_ignored(:'direct', true);
select set_config('request.jwt.claim.sub', :'alpha', false);
select test.expect_error(format('select public.start_audio_call(%L,array[%L::uuid])', :'direct', :'p_beta'), 'call_unavailable');
select set_config('request.jwt.claim.sub', :'beta', false);
select public.set_chat_ignored(:'direct', false);
select set_config('request.jwt.claim.sub', :'alpha', false);
select public.start_audio_call(:'direct',array[:'p_beta'::uuid]) as direct_call \gset
select test.expect_error(format('select public.start_audio_call(%L,array[%L::uuid])', :'direct', :'p_beta'), 'call_busy');
select public.audio_call_action(:'direct_call','leave');
select set_config('request.jwt.claim.sub', :'beta', false);
select test.ok(public.incoming_audio_call() is null, 'canceling a room clears the incoming invitation');
select set_config('request.jwt.claim.sub', :'alpha', false);

select public.create_group('Audio fixture', array[:'p_beta'::uuid, :'p_gamma'::uuid, :'p_outsider'::uuid]) as chat \gset
select public.start_audio_call(:'chat',array[:'p_beta'::uuid, :'p_gamma'::uuid]) as room \gset
select test.expect_error(format('select public.invite_audio_friend(%L,%L)', :'room', :'p_outsider'), 'call_unavailable');
select public.invite_audio_friend(:'room', :'p_friend');
select test.expect_error(format('select public.invite_audio_friend(%L,%L)', :'room', :'p_friend'), 'call_already_invited');
select test.ok(jsonb_array_length(public.audio_call_state(:'room')->'peers') = 3, 'room has four reserved places');
select public.send_friend_request(:'p_outsider');
select set_config('request.jwt.claim.sub', :'outsider', false);
select public.send_friend_request(:'p_alpha');
select set_config('request.jwt.claim.sub', :'alpha', false);
select test.expect_error(format('select public.invite_audio_friend(%L,%L)', :'room', :'p_outsider'), 'call_full');

select set_config('request.jwt.claim.sub', :'outsider', false);
select test.ok(public.audio_call_state(:'room') is null, 'uninvited group members cannot inspect the room');
select test.expect_error(format('select public.audio_call_action(%L,%L)', :'room','accept'), 'call_unavailable');
select test.expect_error('select * from public.audio_call_pairs','permission denied');

select set_config('request.jwt.claim.sub', :'friend', false);
select test.ok(not public.in_chat(:'chat') and public.audio_call_state(:'room')->>'state' = 'invited',
  'a friend can receive a room invitation without joining the group chat');
select public.audio_call_action(:'room','accept');
select test.ok(not public.in_chat(:'chat') and public.audio_call_state(:'room')->>'state' = 'joined',
  'answering does not grant chat access');

select set_config('request.jwt.claim.sub', :'beta', false);
select test.ok(public.audio_call_state(:'room')->>'state' = 'invited'
  and jsonb_array_length(public.audio_call_state(:'room')->'peers') = 0, 'invitation reveals only the inviter');
select public.audio_call_action(:'room','accept');
-- Both sides may have either SDP role, based on the stable UUID ordering.
select case when :'p_alpha'::uuid < :'p_beta'::uuid then :'alpha' else :'beta' end as offer_login,
  case when :'p_alpha'::uuid < :'p_beta'::uuid then :'beta' else :'alpha' end as answer_login,
  least(:'p_alpha'::uuid, :'p_beta'::uuid) as offerer, greatest(:'p_alpha'::uuid, :'p_beta'::uuid) as answerer \gset
select set_config('request.jwt.claim.sub', :'answer_login', false);
select test.expect_error(format('select public.audio_call_action(%L,%L,%L,%L)', :'room','offer', :'offerer', 'v=0 audio'), 'call_unavailable');
select set_config('request.jwt.claim.sub', :'offer_login', false);
select test.expect_error(format('select public.audio_call_action(%L,%L,%L,%L)',
  :'room', 'offer', :'answerer', E'v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\nm=video 9 UDP/TLS/RTP/SAVPF 96'),
  'call_unavailable');
select public.audio_call_action(:'room', 'offer', :'answerer', E'v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\ns=offer');
select set_config('request.jwt.claim.sub', :'answer_login', false);
select test.ok(exists (select from jsonb_array_elements(public.audio_call_state(:'room',true)->'peers') p
  where p->>'id'=:'offerer' and p->>'description'=E'v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\ns=offer'), 'only the paired answerer receives the offer');
select test.ok(not exists (select from jsonb_array_elements(public.audio_call_state(:'room')->'peers') p
  where p->>'description' is not null), 'status polls omit connection details');
select public.audio_call_action(:'room','answer',:'offerer',E'v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\ns=answer');
select set_config('request.jwt.claim.sub', :'friend', false);
select test.ok(not exists (select from jsonb_array_elements(public.audio_call_state(:'room',true)->'peers') p
  where p->>'description' is not null), 'another joined participant cannot read the pair’s network SDP');
select public.audio_call_action(:'room','leave');
select public.audio_call_action(:'room','leave');
select test.ok(public.audio_call_state(:'room')->>'state' = 'ended', 'leaving is idempotent');
reset role;
update public.audio_call_members set expires_at = now() - interval '1 second' where call_id = :'room' and profile_id = :'offerer';
select public.clean_up_audio_calls();
select test.ok(not exists(select from public.audio_call_pairs where call_id = :'room'), 'cleanup clears expired SDP');
rollback;
