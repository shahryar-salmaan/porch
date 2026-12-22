-- 076: Ludo is removed (the owner's decision). Its functions and table go; chess, tic-tac-toe and
-- four in a row stay. Old "Let's play Ludo!" messages stay in chats as plain text.
-- Safe to run more than once.

drop function if exists public.ludo_hide(uuid, boolean);
drop function if exists public.ludo_skip(uuid);
drop function if exists public.ludo_leave(uuid);
drop function if exists public.ludo_move(uuid, int);
drop function if exists public.ludo_roll(uuid);
drop function if exists public.ludo_start(uuid[]);
drop function if exists public.ludo_next(public.ludo_games, int);
drop function if exists public.ludo_movable(int[], int, int);
drop function if exists public.ludo_safe(int);
drop table if exists public.ludo_games;
