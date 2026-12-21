-- Profiles can opt in to letting people they already follow follow them back.
begin;

alter table public.profiles drop constraint if exists profiles_follow_privacy_check;
alter table public.profiles add constraint profiles_follow_privacy_check
check (follow_privacy in ('everyone', 'friends', 'following'));

drop policy if exists "follow people" on public.follows;
create policy "follow people" on public.follows for insert to authenticated with check (
  public.owns(follower) and not public.is_banned() and not public.blocked_either(follower, followee)
  and case (select p.follow_privacy from public.profiles p where p.id = followee)
    when 'everyone' then true
    when 'friends' then public.are_friends(follower, followee)
    when 'following' then exists (
      select from public.follows existing
      where existing.follower = follows.followee and existing.followee = follows.follower and existing.status = 'accepted'
    )
    else false
  end
);

commit;
