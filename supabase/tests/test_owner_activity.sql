-- 067: the owner's activity summary: owner only, reason, recent two-step code, logged.
begin;
select owner_id as owner from public.staff_roles where role = 'owner' limit 1 \gset
select owner_id as adam from public.staff_roles where role = 'admin' limit 1 \gset
select id as p_alice from public.profiles where username = 'alice' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'adam', false);
select set_config('request.jwt.claims',jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text,false);
select test.expect_error(format($$select public.owner_account_activity(%L, 'checking a scam report')$$, :'p_alice'), 'not_allowed');
select set_config('request.jwt.claim.sub', :'owner', false);
select test.expect_error(format($$select public.owner_account_activity(%L, 'short')$$, :'p_alice'), 'reason_required');
select set_config('request.jwt.claims','{}',false);
select test.expect_error(format($$select public.owner_account_activity(%L, 'checking a scam report')$$, :'p_alice'), 'recent_verification_required');
select set_config('request.jwt.claims',jsonb_build_object('aal','aal2','amr',jsonb_build_array(jsonb_build_object('method','totp','timestamp',extract(epoch from now())::bigint)))::text,false);
select test.ok((public.owner_account_activity(:'p_alice', 'checking a scam report')->>'messages_30d') is not null, 'the owner sees the summary');
select test.ok(json_array_length(public.owner_account_activity(:'p_alice', 'checking a scam report')->'messages_by_day') = 14, 'fourteen days of messages');
select test.ok(json_typeof(public.owner_account_activity(:'p_alice', 'checking a scam report')->'top_calls') = 'array', 'who they call with most, in an investigation only');
select set_config('request.jwt.claims','{}',false);
reset role;
select test.ok(exists (select 1 from public.audit_log where action = 'account.investigate_activity' and target_profile = :'p_alice'
  and details->>'reason' = 'checking a scam report'), 'each look is in the audit log with its reason');
rollback;
