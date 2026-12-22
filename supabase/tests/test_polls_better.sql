-- 089: better polls (6 choices, pick several, end early).
begin;
select id as bob from auth.users where email = 'bob@test' \gset
select id as alice from auth.users where email = 'alice@test' \gset
select id as carol from auth.users where email = 'carol@test' \gset
set role authenticated;
select set_config('request.jwt.claim.sub', :'bob', false);
insert into public.posts (author_id, body) values (public.me(), 'Which days?') returning id as multi_post \gset
insert into public.posts (author_id, body) values (public.me(), 'Pick one') returning id as one_post \gset
select public.add_poll(:multi_post, array['Sat','Sun','Mon','Tue','Wed','Thu'], 3, true);
select public.add_poll(:one_post, array['A','B','C']);
select test.ok(jsonb_array_length(public.poll_view(:multi_post)->'options') = 6, 'six choices allowed');
select test.ok((public.poll_view(:multi_post)->>'multi')::boolean and (public.poll_view(:multi_post)->>'is_author')::boolean, 'multi and author flags');

select set_config('request.jwt.claim.sub', :'carol', false);
select public.vote_poll(:multi_post, 0);
select public.vote_poll(:multi_post, 2);
select test.ok(public.poll_view(:multi_post)->'mine_all' = '[0, 2]'::jsonb, 'several choices ticked');
select test.ok((public.poll_view(:multi_post)->>'total')::int = 1, 'total counts people, not ticks');
select test.ok(public.vote_poll(:multi_post, 0)->'mine_all' = '[2]'::jsonb, 'tapping again unticks');
select test.ok((public.poll_view(:multi_post)->>'is_author')::boolean = false, 'carol is not the author');
select test.expect_error(format('select public.end_poll(%s)', :multi_post), 'not_allowed');
select public.vote_poll(:one_post, 0);
select test.ok(public.vote_poll(:one_post, 2)->'mine_all' = '[2]'::jsonb, 'single choice moves the vote');

select set_config('request.jwt.claim.sub', :'bob', false);
select test.ok((public.end_poll(:one_post)->>'ended')::boolean, 'the author ends the poll early');
select set_config('request.jwt.claim.sub', :'alice', false);
select test.expect_error(format('select public.vote_poll(%s, 0)', :one_post), 'has ended');
reset role;
rollback;
