-- 021: a default audience for new posts, and a few special badges. Safe to run more than once.

-- Who new posts are shared with unless you pick something else (like Facebook's "default audience").
alter table public.profiles add column if not exists default_audience text not null default 'public';
alter table public.profiles drop constraint if exists profiles_default_audience_check;
alter table public.profiles add constraint profiles_default_audience_check
  check (default_audience in ('public', 'friends', 'fof', 'only_me'));
grant update (default_audience) on public.profiles to authenticated;

-- Special badges that are never given automatically: staff with the badges.manage power
-- (owner and admins) hand them out from a profile's badge editor. Existing badges are left
-- as they are, so renaming one in the app is kept.
insert into public.badges (key, name, description, icon, automatic) values
  ('porch_staff',     'Porch Staff',     'Part of the team that runs Porch',           'shield',   false),
  ('early_supporter', 'Early supporter', 'Helped Porch grow when it was small',        'heart',    false),
  ('bug_hunter',      'Bug hunter',      'Found and reported a real problem in Porch', 'zap',      false),
  ('creator',         'Creator',         'Makes things people love on Porch',          'sparkles', false),
  ('legend',          'Porch Legend',    'The rarest badge on Porch',                  'trophy',   false)
on conflict (key) do nothing;
