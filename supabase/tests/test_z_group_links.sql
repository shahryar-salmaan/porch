-- 195: a group's link opens without an account, and tells little
\set ON_ERROR_STOP on
begin;
insert into public.communities (slug, name, description, privacy) values ('zz-walks', 'Zz walks', 'Every Sunday', 'public'), ('zz-hidden', 'Zz hidden', 'Our secret plan', 'private');
set local role anon;
select test.ok(public.public_group('ZZ-walks') ->> 'description' = 'Every Sunday' and (public.public_group('zz-walks') ->> 'members')::int = 0, 'a public group');
select test.ok(public.public_group('zz-hidden') ->> 'name' = 'Zz hidden' and public.public_group('zz-hidden') ->> 'description' = '', 'a private group says only its name');
select test.ok(public.public_group('zz-nobody') is null, 'no such group');
reset role;
rollback;
