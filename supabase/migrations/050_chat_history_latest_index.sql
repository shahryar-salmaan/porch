-- PostgREST orders the newest message page by id DESC NULLS LAST. The
-- existing (chat_id, id DESC) index defaults to NULLS FIRST, so for this
-- query PostgreSQL can have to scan and sort an entire long conversation.
-- Add the matching order without dropping the older index or changing access.
-- Run this statement by itself, outside an explicit transaction.
create index concurrently if not exists messages_chat_newest_idx
  on public.messages (chat_id, id desc nulls last);
