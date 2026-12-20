-- Local benchmark fixture. Run once in the disposable database built by tests/run.sh.
\set ON_ERROR_STOP on
begin;
insert into auth.users (email, raw_user_meta_data)
select 'bench' || n || '@example.test',
       jsonb_build_object('username','feedbench' || n,'display_name','Feed benchmark')
from generate_series(1, 256) as users(n);

create temporary table bench_profiles on commit drop as
select substring(p.username from 10)::integer as n, p.id
from public.profiles p where p.username ~ '^feedbench[0-9]+$';

update public.profiles p set is_private = true
from bench_profiles f where p.id = f.id and f.n > 2 and f.n % 19 = 0;

insert into public.follows(follower,followee,status)
select v.id,a.id,'accepted'
from bench_profiles v cross join bench_profiles a
where (v.n = 1 and a.n between 3 and 160) or (v.n = 2 and a.n between 3 and 22);

insert into public.follows(follower,followee,status)
select a.id,v.id,'accepted'
from bench_profiles v cross join bench_profiles a
where (v.n = 1 and a.n between 3 and 58) or (v.n = 2 and a.n between 3 and 9);

insert into public.feed_unfollows(viewer,author)
select v.id,a.id from bench_profiles v cross join bench_profiles a
where v.n in (1,2) and a.n between 200 and 209;

insert into public.posts(author_id,body,audience,created_at,boost)
select a.id, 'feed-benchmark ' || repeat('synthetic post ', 10),
       case when (a.n + posts.n) % 13 = 0 then 'friends' when (a.n + posts.n) % 21 = 0 then 'only_me'
            when (a.n + posts.n) % 31 = 0 then 'custom' when (a.n + posts.n) % 37 = 0 then 'fof' else 'public' end,
       now() - case when posts.n <= 32 then make_interval(hours => 18 * posts.n + a.n % 100)
                    else make_interval(hours => 720 + 9 * posts.n + a.n % 100) end,
       case when posts.n % 19 = 0 then 2 when posts.n % 23 = 0 then 0.1 else 1 end
from bench_profiles a cross join generate_series(1, 64) as posts(n)
where a.n > 2;

insert into public.post_views(profile_id,post_id,first_seen,last_seen,dwell_ms)
select v.id,p.id,now() - interval '1 hour', now() - interval '1 hour',
       case when (v.n+p.id) % 3 = 0 then 4500 else 1500 end
from bench_profiles v cross join public.posts p
where p.body like 'feed-benchmark %' and p.created_at > now() - interval '30 days'
  and (v.n+p.id) % 9 = 0 and (p.id % 7) <> 0;

insert into public.likes(post_id,user_id,kind)
select p.id,v.id,'love' from bench_profiles v cross join public.posts p
where p.body like 'feed-benchmark %' and p.created_at > now() - interval '30 days'
  and (v.n+p.id) % 61 = 0 and p.id % 3 = 0;

insert into public.reposts(post_id,profile_id)
select p.id,v.id from bench_profiles v cross join public.posts p
where p.body like 'feed-benchmark %' and p.created_at > now() - interval '30 days'
  and (v.n+p.id) % 127 = 0 and p.id % 13 = 0;
commit;
analyze;
select count(*) filter (where created_at > now() - interval '30 days') as recent_posts, count(*) as all_posts
from public.posts where body like 'feed-benchmark %';
select count(*) as view_rows from public.post_views;
