# Feed query benchmark

Run this only on a disposable PostgreSQL 16 instance with a local superuser. The test runner creates and resets its database. The seed uses 256 synthetic accounts, 16,256 posts including 8,128 in the ranked window, and about 198,000 view rows. The two viewers have different follow and mutual-follow counts. The loaded fixture should stay in place between plan captures.

```sh
bash supabase/tests/run.sh
psql -X -d porch_test -f supabase/benchmarks/feed_seed.sql
psql -X -At -d porch_test -f supabase/benchmarks/feed_explain.sql > after.plan 2> after.nested.plan
{
  printf 'begin;\n'
  sed -n '/^create or replace function public.feed_posts/,$p' supabase/migrations/033_mutual_follows.sql
} | psql -X -v ON_ERROR_STOP=1 -d porch_test
psql -X -At -d porch_test -f supabase/benchmarks/feed_explain.sql > before.plan 2> before.nested.plan
psql -X -v ON_ERROR_STOP=1 -d porch_test -f supabase/migrations/039_feed_page_performance.sql
```

Compare the outer execution time and shared hit/read counters for the same calls. The nested plans break down the SQL function under the outer scan, including post scans, repeated subplans, view counts, and sorts. JIT is disabled for both captures to isolate execution. For a cold shared-buffer comparison, restart the disposable instance before each capture and run the same call first. Shared-buffer reads may be served from the operating system cache.
