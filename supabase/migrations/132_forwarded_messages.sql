-- 132: "Forwarded" over a message that was sent on from another chat.
-- The app says so when it sends. Nobody can change it afterwards: people may only
-- update a message's words and its "deleted" mark (001). It never says where the message came from.
begin;
alter table public.messages add column if not exists forwarded boolean not null default false;
commit;
notify pgrst, 'reload schema';
