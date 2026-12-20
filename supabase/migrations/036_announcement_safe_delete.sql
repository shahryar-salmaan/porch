-- Fix announcement removal under safe-update protection.
create or replace function public.set_announcement(p_body text, p_link text default null, p_tone text default 'info')
returns void language plpgsql security definer set search_path = public as $$
declare v_body text := nullif(trim(coalesce(p_body, '')), '');
        v_link text := nullif(trim(coalesce(p_link, '')), '');
begin
  if not public.has_perm('platform.config') then raise exception 'not_allowed'; end if;
  if v_body is null then
    delete from public.site_announcement where id = 1;
    perform public.audit('announcement.cleared', null);
    return;
  end if;
  if v_link is not null and (v_link !~ '^https://' or char_length(v_link) > 300) then raise exception 'bad_link'; end if;
  insert into public.site_announcement (id, body, link, tone, updated_by, updated_at)
  values (1, left(v_body, 300), v_link, coalesce(nullif(p_tone, ''), 'info'), public.me(), now())
  on conflict (id) do update set body = excluded.body, link = excluded.link, tone = excluded.tone,
                                 updated_by = excluded.updated_by, updated_at = now();
  perform public.audit('announcement.set', null, jsonb_build_object('body', left(v_body, 300)));
end;
$$;
