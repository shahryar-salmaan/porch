-- Porch 153: no limit on how many Coin matches a day (the owner's wish).
-- The rule games.coin_per_day stays for the owner (Staff tools > Rules): 0, the usual now, is no limit.
-- The amount never had a real limit since 145: nobody can put in more than they have. Safe to run more than once.
begin;

do $$
declare d text := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), ''); n text;
begin
  n := regexp_replace(d, $x$\('games\.coin_per_day'[^\n]*$x$,
    $x$('games.coin_per_day',          'Games',        'Coin matches a day, each person', '0 = no limit. Matches where everyone got their coins back don''t count.', 0, 0, 1000),$x$, 'n');
  if n not like $x$%'0 = no limit. Matches where%$x$ then raise exception 'migration 153: rule_catalog looks different'; end if;
  execute n;
end $$;

-- 1000000 = no limit; the apps don't show a number then
create or replace function porch_private.coin_matches_left(p_profile uuid)
returns int language sql stable security definer set search_path = '' as $$
  select case when public.rule('games.coin_per_day') = 0 then 1000000 else
    greatest(0, public.rule('games.coin_per_day') - (select greatest(0, count(*) filter (where kind = 'match_in') - count(*) filter (where kind = 'match_back'))::int
      from public.coin_ledger where profile_id = p_profile and kind in ('match_in', 'match_back') and created_at > now() - interval '1 day')) end;
$$;
revoke all on function porch_private.coin_matches_left(uuid), porch_private.rule_catalog() from public, anon, authenticated;

commit;
