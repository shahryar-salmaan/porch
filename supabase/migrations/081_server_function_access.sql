-- 081: two server functions were refused by the database (found in the live logs, Dec 22).
-- The server key (service_role) only gets the columns each function needs (see 004, 029, 031).
--  - push: "Ann reacted 😂 to your post" reads which reaction it was. It was refused every time,
--    so reaction notifications never said which reaction.
--  - link-preview: keeps one copy of each link's preview. Saving it was refused, so every view of a
--    new link fetched the website again and counted against the person's 60 an hour.
-- Safe to run more than once.

grant select (post_id, user_id, kind) on public.likes to service_role;
grant select, insert, update on public.link_previews to service_role;
