-- 130: the shape of a voice message: only small numbers, can't be changed, gone when deleted.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
insert into public.chats (kind, name, created_by) values ('group', 'Voices', :'p_alice') returning id as chat \gset
insert into public.chat_members (chat_id, profile_id) values (:'chat', :'p_alice');
select 'chat-media/' || :'p_alice' || '/' || :'chat' || '/1-voice.m4a' as clip \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, audio_url, audio_ms, audio_wave) values (%L, %L, '', %L, 6000, 'hello there')$$, :'chat', :'p_alice', :'clip'), 'audio_wave');
insert into public.messages (chat_id, sender_id, body, audio_url, audio_ms, audio_wave) values (:'chat', :'p_alice', '', :'clip', 6000, '0123456789abcdef') returning id as msg \gset
select test.ok((select audio_wave = '0123456789abcdef' from public.messages where id = :msg), 'the wave is kept');
select test.expect_error(format($$update public.messages set audio_wave = 'ffffffff' where id = %s$$, :msg), 'permission denied');
insert into public.messages (chat_id, sender_id, body, audio_url, audio_ms) values (:'chat', :'p_alice', '', :'clip', 6000);
update public.messages set deleted_at = now() where id = :msg;
reset role;
select test.ok((select audio_url is null and audio_ms is null and audio_wave is null from public.messages where id = :msg), 'a deleted voice message leaves no wave');
rollback;
