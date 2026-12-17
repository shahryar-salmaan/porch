-- Porch: hearts instead of thumbs.
-- The default reaction is now "love" (a heart). Earlier likes become hearts,
-- and new likes from older app versions (which send no kind) are hearts too.
-- "like" stays allowed so very old app versions keep working; the apps no longer offer it.
-- Safe to run more than once.

alter table public.likes alter column kind set default 'love';
update public.likes set kind = 'love' where kind = 'like';
update public.message_reactions set emoji = 'love' where emoji = 'like';
