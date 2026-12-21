# Pins, badges and chat improvements

## Before merging

1. Check Supabase project health, database latency and disk I/O. If the project is experiencing timeouts, pause. Confirm a recent recoverable backup before changing production.
2. Confirm Porch has already applied changes through 046. This update works without the separate audio call migration 047. For a read-only check run

```sql
select to_regclass('public.profile_badges') as badges,
       to_regclass('public.ignored_chats') as ignored,
       to_regprocedure('public.set_chat_disappearing(uuid,integer)') as timers;
```

All three should have values. If anything is missing, check the migration history first.

3. In the Supabase SQL Editor, open a new query and run the **entire** file [048_pins_and_badge_display.sql](../supabase/migrations/048_pins_and_badge_display.sql) once. It runs as one transaction with a two-second lock timeout. If the editor times out, check the result below before retrying. Do not run the test scripts or schema.sql against production.
4. In a new query check

```sql
select to_regclass('public.profile_pins') as posts,
       to_regclass('public.comment_pins') as comments,
       to_regclass('public.message_pins') as messages,
       to_regclass('public.hidden_badges') as hidden,
       to_regprocedure('public.set_pin(text,bigint,boolean)') as pins,
       to_regprocedure('public.earned_badges(uuid)') as earned;
```

All six should have values. Wait for the API to recognize the new tables and functions. If a check fails, keep the old clients and investigate before merging.

5. Check the branch build on a phone with two consenting test accounts. Use disposable test content. Only the owner should merge after the checks pass. Main builds can publish automatically.

## Phone and browser checks

- Open Chats and switch between All, Unread and Groups. Check the menu for requests and ignored chats. Quote a message with several emoji. Play, pause, scrub and replay a voice note. Check light and dark modes and a large font.
- With chat heads already enabled, take one phone offline. Send several messages from the other account. Reconnect and check that the latest preview stays opaque, can be dismissed and opens the right room.
- Long press a permanent message. Pin it, reopen the conversation on the other client, replace it, then unpin. Check a group admin and regular member. Deleted and disappearing messages should never appear as pins.
- On your own profile, pin a post from its menu. Check a second account cannot see a private post. Pin a top-level comment under your own post and verify replies stay with it.
- Hide an earned badge and check the profile from a fresh session, then restore it. Verification stays unchanged. Copy the profile URL and confirm it respects sign-in and privacy.
- A chat reaction or chat mention should not increment the main alerts count. A comment mention still should. Scroll For You and check that a new-post prompt leads to a visible addition.

If client problems appear after release, stop the rollout and revert the client changes with a new reviewed build. Leave the additive tables intact. Dropping them loses user choices, and restoring the old badge view could reveal hidden badges.
