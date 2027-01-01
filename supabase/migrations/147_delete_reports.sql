-- 147: the owner can delete a resolved report for good (the owner's wish): the copy it kept of the words, and the
-- picture of something that was removed, when nothing else uses it. Owner role only: for the others a report is the
-- record of what staff did. The audit log keeps that it was deleted, never what it said. Safe to run again.
begin;
create or replace function public.delete_report(p_report bigint)
returns void language plpgsql volatile security definer set search_path = public, pg_temp as $$
declare r public.reports; n text;
begin
  if public.staff_role() is distinct from 'owner' or public.is_banned() then raise exception 'not_allowed'; end if;
  select * into r from public.reports where id = p_report for update;
  if r.id is null then return; end if;
  if not r.resolved then raise exception 'not_resolved'; end if;
  delete from public.reports where id = p_report;
  -- the picture goes only when what was reported is gone and nobody uses the same file
  if num_nonnulls(r.post_id, r.comment_id, r.message_id, r.profile_id) = 0 and r.reported_author is not null then
    n := porch_private.own_photo(r.reported_image, r.reported_author);
    if n is not null
       and not exists (select from public.posts where author_id = r.reported_author and (image_url = r.reported_image or additional_image_urls @> array[r.reported_image]))
       and not exists (select from public.comments where author_id = r.reported_author and image_url = r.reported_image)
       and not exists (select from public.stories where profile_id = r.reported_author and image_url = r.reported_image)
       and not exists (select from public.profiles where id = r.reported_author and (avatar_url like r.reported_image || '%' or cover_url like r.reported_image || '%'))
       and not exists (select from public.reports where reported_image = r.reported_image) then
      delete from public.stored_files where bucket = 'photos' and name = n;
      insert into public.files_to_delete (names) values (array[n]);
    else n := null;
    end if;
  end if;
  perform public.audit('report.deleted', r.reported_author, jsonb_build_object('report_id', p_report, 'picture', n is not null));
end $$;
revoke all on function public.delete_report(bigint) from public, anon;
grant execute on function public.delete_report(bigint) to authenticated;
commit;
notify pgrst, 'reload schema';
