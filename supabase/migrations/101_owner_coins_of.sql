-- 101: the owner sees how many coins a profile has while adding or taking some (097).
-- Safe to re-run.
create or replace function public.owner_coins_of(p_profile uuid)
returns bigint language plpgsql stable security definer set search_path = public as $$
begin
  if public.staff_role() is distinct from 'owner' then raise exception 'not_allowed'; end if;
  return coalesce((select balance from public.coin_balances where profile_id = p_profile), 0);
end;
$$;
revoke all on function public.owner_coins_of(uuid) from public, anon;
grant execute on function public.owner_coins_of(uuid) to authenticated;
