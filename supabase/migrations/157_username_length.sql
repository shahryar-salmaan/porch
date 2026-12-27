-- Porch 157: how short and how long a username can be is a rule the owner can change (the owner's wish). Safe to run more than once.
-- 3 to 20 characters stays the hard limit for everybody (mentions look for that); the rules can only be stricter. It counts for
-- new and changed usernames; those people have stay. The owner role is free of it, within 3 to 20.
begin;

/** Null when the length is fine, else "username_length <from> <to>", which the apps turn into words. */
create or replace function porch_private.username_length_problem(p_username text)
returns text language sql stable security definer set search_path = '' as $$
  select case when char_length(p_username) between least(r.a, r.b) and greatest(r.a, r.b) then null
              else format('username_length %s %s', least(r.a, r.b), greatest(r.a, r.b)) end
    from (select public.rule('names.username_min') as a, public.rule('names.username_max') as b) r;
$$;
revoke all on function porch_private.username_length_problem(text) from public, anon, authenticated;

do $$
declare d text; a text;
begin
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  if d not like '%names.username_min%' then
    a := '    (''names.username_days''';
    if position(a in d) = 0 then raise exception 'migration 157: rule_catalog looks different'; end if;
    execute replace(d, a, '    (''names.username_min'',        ''Names'',        ''Shortest username (characters)'',   ''For new and changed usernames. Those people have stay, and you are free of it.'', 3, 3, 20),
    (''names.username_max'',        ''Names'',        ''Longest username (characters)'',    '''', 20, 3, 20),
' || a);
  end if;
  -- a switch explains itself, in both apps
  d := replace(pg_get_functiondef('porch_private.rule_catalog()'::regprocedure), chr(13), '');
  execute replace(d, '1 = open, 0 = paused (for example during a spam attack).', 'Turn off to pause them, for example during a spam attack.');
  d := replace(pg_get_functiondef('porch_private.name_rules()'::regprocedure), chr(13), '');
  if d not like '%username_length_problem%' then
    a := '    if porch_private.is_reserved(new.username) then';
    if position(a in d) = 0 then raise exception 'migration 157: name_rules looks different'; end if;
    execute replace(d, a, '    if porch_private.username_length_problem(new.username) is not null then raise exception ''%'', porch_private.username_length_problem(new.username); end if;
' || a);
  end if;
  d := replace(pg_get_functiondef('public.username_status(text)'::regprocedure), chr(13), '');
  if d not like '%username_length_problem%' then
    a := '  if porch_private.is_reserved(v)';
    if position(a in d) = 0 then raise exception 'migration 157: username_status looks different'; end if;
    execute replace(d, a, '  if porch_private.username_length_problem(v) is not null then return porch_private.username_length_problem(v); end if;
' || a);
  end if;
end $$;
revoke all on function porch_private.rule_catalog(), porch_private.name_rules() from public, anon, authenticated;
-- the colourful badges have a picture of their own for this one
update public.badges set icon = 'bug' where key = 'bug_hunter' and icon = 'zap';
notify pgrst, 'reload schema';

commit;
