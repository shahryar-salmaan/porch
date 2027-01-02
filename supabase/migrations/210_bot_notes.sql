-- 210: a bot can write a note, the short line above its picture that is gone after a day (the owner's wish, 2 Jan 2027, for Lily).
-- Like posting: only a bot our team allowed to post. Everyone may see it, and staff can remove it like any other note.
-- Safe to run more than once.
begin;

/** The bot's own note, 60 letters at most; without words it is taken away. */
create or replace function public.bot_note(p_key text, p_text text default null)
returns void language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); v_text text := trim(regexp_replace(coalesce(p_text, ''), '\s+', ' ', 'g'));
begin
  if v_text = '' then delete from public.notes where profile_id = v_bot; return; end if;
  if (select can_post from public.bots where profile_id = v_bot) <> 'yes' then raise exception 'posting needs approval: ask in Settings > Developer'; end if;
  if char_length(v_text) > 60 then raise exception 'a note has 60 letters at most'; end if;
  perform porch_private.bot_slow(v_bot, 'notes', 5);
  if (select n from porch_private.bot_days where bot = v_bot and what = 'notes' and day = (now() at time zone 'Asia/Dhaka')::date) > 10 then
    raise exception 'enough for today: at most 10 notes a day';
  end if;
  insert into public.notes (profile_id, body, audience) values (v_bot, v_text, 'everyone')
  on conflict (profile_id) do update set body = excluded.body, audience = excluded.audience;
end $$;
revoke execute on function public.bot_note(text, text) from public;
grant execute on function public.bot_note(text, text) to anon, authenticated;

/** Notes of bots you follow or made: a bot has no friends, and the row at the top of Chats shows only friends' notes. */
create or replace function public.bot_notes()
returns table(profile_id uuid, body text, audience text, created_at timestamptz, expires_at timestamptz, profile jsonb)
language sql stable security definer set search_path = '' as $$
  with m as materialized (select public.me() as id),
  near as (select f.followee as id from m join public.follows f on f.follower = m.id and f.status = 'accepted'
           union
           select b.profile_id from m join public.profile_owners o on o.profile_id = m.id join public.bots b on b.owner_id = o.owner_id)
  select n.profile_id, n.body, n.audience, n.created_at, n.expires_at,
         jsonb_build_object('id', p.id, 'username', p.username, 'display_name', p.display_name, 'avatar_url', p.avatar_url, 'verified', p.verified, 'is_bot', true)
    from near join public.notes n on n.profile_id = near.id and n.audience = 'everyone' and n.expires_at > now()
    join public.profiles p on p.id = n.profile_id and p.is_bot
   where not exists (select 1 from m join public.blocks x on (x.blocker = m.id and x.blocked = p.id) or (x.blocker = p.id and x.blocked = m.id))
   order by n.created_at desc
$$;
revoke execute on function public.bot_notes() from public, anon;
grant execute on function public.bot_notes() to authenticated;

commit;
