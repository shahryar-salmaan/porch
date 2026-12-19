-- 023: one early badge, "Early supporter".
-- Safe to run more than once.
--
-- Porch had two badges that meant almost the same thing: "Early member" (given
-- automatically to the first 100 people) and "Early supporter" (given by hand, update 021).
-- Now there is only "Early supporter": the first 100 people get it automatically, and
-- staff can still give it to anyone else by hand. "Early member" is removed.

update public.badges
   set description = 'One of the first people to support Porch'
 where key = 'early_supporter';

create or replace view public.profile_badges as
select
  p.id,
  array_remove(array[
    case when p.is_founder then 'founder' end,
    case when r.join_rank <= 100 then 'early_supporter' end,   -- main profiles only
    case when o.is_main and exists (select 1 from public.bots b where b.owner_id = o.owner_id
                                     and (b.can_post = 'yes' or b.can_read = 'yes')) then 'bot_developer' end
  ], null) || coalesce((select array_agg(a.badge_key order by a.created_at) from public.badge_awards a
                         where a.profile_id = p.id
                           -- given by hand to someone who already has it automatically: show it once
                           and not (a.badge_key = 'early_supporter' and coalesce(r.join_rank <= 100, false))), '{}') as badges
from public.profiles p
left join public.profile_owners o on o.profile_id = p.id
left join (select pr.id, row_number() over (order by pr.created_at) as join_rank
             from public.profiles pr
             join public.profile_owners po on po.profile_id = pr.id and po.is_main) r on r.id = p.id;

delete from public.badges where key = 'early_member';
