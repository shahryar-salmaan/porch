-- 120: coins show in the chat, only send_coins makes the card, and nobody is told twice.
begin;
select po.owner_id as alice, p.id as p_alice from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'alice' \gset
select po.owner_id as carol, p.id as p_carol from public.profiles p join public.profile_owners po on po.profile_id = p.id where p.username = 'carol' \gset
delete from public.blocks where :'p_alice' in (blocker, blocked) and :'p_carol' in (blocker, blocked);
delete from public.friendships where :'p_alice' in (requester, addressee) and :'p_carol' in (requester, addressee);
delete from public.chats where direct_key = least(:'p_alice', :'p_carol') || ':' || greatest(:'p_alice', :'p_carol');
insert into public.coin_balances (profile_id, balance) values (:'p_alice', 1000) on conflict (profile_id) do update set balance = 1000;
delete from public.coin_ledger where profile_id = :'p_alice';
delete from public.notifications where user_id = :'p_carol';
select gen_random_uuid() as req \gset
create temp view told as select count(*) as n from public.notifications f join public.notices x on x.id = f.notice_id where x.kind = 'coins';
create temp view cards as select m.* from public.messages m where m.coins is not null;
grant select on told, cards to authenticated;

-- not friends and no chat: the notice, as before
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select public.send_coins(:'p_carol', 5, '', gen_random_uuid());
reset role;
select test.ok((select n from told) = 1 and (select count(*) from cards) = 0, 'a stranger gets the notice, no chat is opened');

-- friends: a card in their chat, made once even when the phone tries again
insert into public.friendships (requester, addressee, status) values (:'p_alice', :'p_carol', 'accepted');
set role authenticated;
select public.send_coins(:'p_carol', 50, ' For the tea ', :'req');
select public.send_coins(p_to => :'p_carol', p_amount => 50, p_note => ' For the tea ', p_request => :'req');
reset role;
select test.ok((select count(*) from cards) = 1 and (select n from told) = 1, 'one card, and no second notice');
select test.ok((select body = E'🪙 Sent 50 Porch coins\nFor the tea' and coins = jsonb_build_object('amount', 50, 'to', :'p_carol'::uuid, 'note', 'For the tea') and sender_id = :'p_alice' from cards), 'the card says how many, to whom and the note');
select test.ok((select balance from public.coin_balances where profile_id = :'p_alice') = 945, 'and the coins moved once');
select id as card, chat_id as chat from cards \gset

-- nobody can fake or change a card
set role authenticated;
select test.expect_error(format($$insert into public.messages (chat_id, sender_id, body, coins) values (%L, %L, 'x', '{"amount": 9999}')$$, :'chat', :'p_alice'), 'not_allowed');
select test.expect_error(format($$update public.messages set body = 'Sent 9999' where id = %s$$, :card), 'not_allowed');
select test.expect_error(format($$select porch_private.coin_message(%L, %L, 9999, '', null, gen_random_uuid())$$, :'p_alice', :'p_carol'), 'permission denied');
select set_config('request.jwt.claim.sub', :'carol', false);
select test.ok((select count(*) from cards) = 1, 'the other person sees it');
reset role;

-- muted: the message is quiet, so the notice tells them
update public.chat_members set muted_until = now() + interval '1 day' where chat_id = :'chat' and profile_id = :'p_carol';
set role authenticated;
select set_config('request.jwt.claim.sub', :'alice', false);
select public.send_coins(:'p_carol', 1, '', gen_random_uuid());
reset role;
select test.ok((select count(*) from cards where body = '🪙 Sent 1 Porch coin') = 1 and (select n from told) = 2, 'a muted chat gets the card and the notice');

-- deleting the card takes nothing back
set role authenticated;
update public.messages set deleted_at = now() where id = :card;
reset role;
select test.ok((select coins is null and body = '' from public.messages where id = :card) and (select balance from public.coin_balances where profile_id = :'p_alice') = 944, 'a deleted card is empty, the coins stay sent');

-- from a group: the card is there, with the name; not from a group they aren't in
insert into public.chats (kind, name, created_by) values ('group', 'Tea', :'p_alice') returning id as grp \gset
insert into public.chat_members (chat_id, profile_id) values (:'grp', :'p_alice');
set role authenticated;
select public.send_coins(:'p_carol', 2, '', gen_random_uuid(), :'grp');
reset role;
select test.ok((select count(*) from cards where chat_id = :'grp') = 0 and (select count(*) from cards where chat_id = :'chat' and (coins->>'amount')::int = 2) = 1, 'someone outside the group: their own chat instead');
insert into public.chat_members (chat_id, profile_id) values (:'grp', :'p_carol');
set role authenticated;
select public.send_coins(:'p_carol', 3, '', gen_random_uuid(), :'grp');
reset role;
select test.ok((select body like '🪙 Sent 3 Porch coins to %' from cards where chat_id = :'grp') and (select n from told) = 4, 'the group sees who got them, and they are told');
rollback;
