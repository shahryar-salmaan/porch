-- 024: Early supporter gets the original sprout icon back. Safe to run more than once.
update public.badges set icon = 'sprout' where key = 'early_supporter';
