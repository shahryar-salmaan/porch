-- Data that looks like a live Porch database BEFORE migration 003
-- (invite-only sign-up, is_admin flags), so the tests check the upgrade too.
insert into public.invite_codes (code, uses_left) values ('TESTCODE', 100);
insert into auth.users (email, raw_user_meta_data) values
  ('owner@test', '{"invite_code":"TESTCODE","username":"shahryar","display_name":"Shahryar"}'),
  ('adam@test',  '{"invite_code":"TESTCODE","username":"adam","display_name":"Adam"}'),
  ('alice@test', '{"invite_code":"TESTCODE","username":"alice","display_name":"Alice"}'),
  ('bob@test',   '{"invite_code":"TESTCODE","username":"bob","display_name":"Bob"}'),
  ('carol@test', '{"invite_code":"TESTCODE","username":"carol","display_name":"Carol"}');
update public.profiles set is_admin = true, is_founder = true where username = 'shahryar';
update public.profiles set is_admin = true where username = 'adam';
insert into public.posts (author_id, body) select id, 'Hello from before the upgrade' from public.profiles where username = 'alice';
