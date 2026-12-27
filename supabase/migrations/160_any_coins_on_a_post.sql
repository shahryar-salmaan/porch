-- Porch 160: any amount of coins on a post, up to what somebody has (the owner's wish; it was 1000 at most). Safe to run more than once.
begin;
do $$
declare d text; n text;
begin
  d := replace(pg_get_functiondef('public.gift_post(bigint,bigint,uuid)'::regprocedure), chr(13), '');
  if d like '%p_amount > 1000%' then
    n := replace(d, 'p_amount < 1 or p_amount > 1000', 'p_amount < 1');
    if n = d then raise exception 'migration 160: gift_post looks different'; end if;
    execute n;
  end if;
end $$;
revoke all on function public.gift_post(bigint, bigint, uuid) from public, anon;
grant execute on function public.gift_post(bigint, bigint, uuid) to authenticated;
commit;
