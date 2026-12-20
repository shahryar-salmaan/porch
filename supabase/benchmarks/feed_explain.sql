-- Local only. Keep diagnostic JIT settings the same for both versions.
set jit = off;
\set ON_ERROR_STOP on
\timing on
set statement_timeout = '120s';
load 'auto_explain';
set auto_explain.log_min_duration = '100ms';
set auto_explain.log_analyze = on;
set auto_explain.log_buffers = on;
set auto_explain.log_timing = off;
set auto_explain.log_nested_statements = on;
set auto_explain.log_level = notice;
set auto_explain.log_format = json;
set client_min_messages = notice;
select id as wide from auth.users where email = 'bench1@example.test' \gset
select id as narrow from auth.users where email = 'bench2@example.test' \gset
set role authenticated;
set request.jwt.claim.sub = :'wide';
\echo BENCH_WIDE_FOR_YOU
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('for_you',null,20,null,null,null,0);
\echo BENCH_WIDE_FOLLOWING
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('following',null,20,null,null,null,0);
\echo BENCH_WIDE_FRIENDS
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('friends',null,20,null,null,null,0);
set request.jwt.claim.sub = :'narrow';
\echo BENCH_NARROW_FOR_YOU
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('for_you',null,20,null,null,null,0);
\echo BENCH_NARROW_FOLLOWING
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('following',null,20,null,null,null,0);
\echo BENCH_NARROW_FRIENDS
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('friends',null,20,null,null,null,0);
\echo BENCH_NARROW_FOR_YOU_PAGE_TWO
explain (analyze, buffers, timing off, format json) select * from public.feed_posts('for_you',null,20,null,null,null,20);
