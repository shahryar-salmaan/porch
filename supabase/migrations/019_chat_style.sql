-- 019: chat themes and a quick reaction ("like button"), like Messenger. Safe to run more than once.
--
-- Each chat can have a colour theme and its own quick reaction (the button next to the
-- message box that sends one big emoji). Anyone in the chat can change them, and a grey
-- line in the chat says who changed what. Nobody outside the chat can see or change them.
-- Empty (null) means the default: Porch's own colours and ❤️.

alter table public.chats add column if not exists theme text;
alter table public.chats add column if not exists quick_emoji text;

alter table public.chats drop constraint if exists chats_theme_check;
alter table public.chats add constraint chats_theme_check check (theme in
  ('sunset', 'ocean', 'forest', 'berry', 'lavender', 'candy', 'midnight', 'mono', 'gold', 'love'));
alter table public.chats drop constraint if exists chats_quick_emoji_check;
-- one emoji (some are several characters joined together), never words or links
alter table public.chats add constraint chats_quick_emoji_check check (
  char_length(quick_emoji) between 1 and 16 and quick_emoji !~ '[[:alnum:][:space:]<>/:.]');

create or replace function public.set_chat_theme(p_chat uuid, p_theme text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_theme text := nullif(nullif(lower(trim(coalesce(p_theme, ''))), ''), 'default');
begin
  if public.is_banned() or not public.in_chat(p_chat) then raise exception 'not_allowed'; end if;
  update public.chats set theme = v_theme where id = p_chat and theme is distinct from v_theme;
  if not found then return; end if;
  perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' changed the theme to '
    || case when v_theme is null then 'Classic' else initcap(v_theme) end);
end;
$$;

create or replace function public.set_chat_emoji(p_chat uuid, p_emoji text)
returns void language plpgsql security definer set search_path = public as $$
declare
  v_me uuid := public.me();
  v_emoji text := nullif(trim(coalesce(p_emoji, '')), '');
begin
  if public.is_banned() or not public.in_chat(p_chat) then raise exception 'not_allowed'; end if;
  if v_emoji = '❤️' then v_emoji := null; end if;   -- the default
  update public.chats set quick_emoji = v_emoji where id = p_chat and quick_emoji is distinct from v_emoji;
  if not found then return; end if;
  perform public.chat_event(p_chat, v_me, public.pname(v_me) || ' set the quick reaction to ' || coalesce(v_emoji, '❤️'));
end;
$$;

revoke execute on function public.set_chat_theme(uuid, text), public.set_chat_emoji(uuid, text) from public, anon;
grant execute on function public.set_chat_theme(uuid, text), public.set_chat_emoji(uuid, text) to authenticated;
