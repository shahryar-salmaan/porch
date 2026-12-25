-- 130: voice messages show the shape of the voice (a wave), like Messenger.
-- audio_wave is up to 64 small numbers (0-f): how loud each part is. No words, nothing you could hear.
-- It goes when the message is deleted, like the clip itself.
-- Safe to run more than once.
begin;
set local lock_timeout = '5s';
alter table public.messages add column if not exists audio_wave text;
alter table public.messages drop constraint if exists messages_audio_wave_check;
alter table public.messages add constraint messages_audio_wave_check
  check (audio_wave ~ '^[0-9a-f]{8,64}$');

-- As in update 005, plus audio_wave.
create or replace function public.messages_guard()
returns trigger language plpgsql set search_path = public as $$
begin
  if tg_op = 'INSERT' then
    if new.kind = 'system' and coalesce(current_setting('porch.system_message', true), '') <> 'on' then
      raise exception 'not_allowed';
    end if;
  else
    new.kind := old.kind;
    if old.kind = 'system' then return old; end if;   -- event lines can't be edited or deleted
    if new.deleted_at is not null then new.audio_url := null; new.audio_ms := null; new.audio_wave := null;
    else new.audio_url := old.audio_url; new.audio_ms := old.audio_ms; new.audio_wave := old.audio_wave; end if;
  end if;
  return new;
end;
$$;
commit;
notify pgrst, 'reload schema';
