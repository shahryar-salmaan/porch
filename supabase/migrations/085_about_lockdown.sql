-- 085: only the owner (and admins) read profile_details directly; everyone else goes through
-- profile_about() (084), which applies each item's own audience and hides the birth year.
-- Apply AFTER the website and Android app that use profile_about are live: older versions read the
-- table directly and would show an empty About box for other people.
-- Safe to run more than once.

drop policy if exists "see allowed details" on public.profile_details;
create policy "see allowed details" on public.profile_details for select to authenticated
  using (public.owns(profile_id) or public.is_admin());
