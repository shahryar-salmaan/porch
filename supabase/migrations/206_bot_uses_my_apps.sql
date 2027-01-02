-- 206: your own bot can use your Notes, Tasks, Calendar and Wallet, when you let it (the owner's wish, 2 Jan 2027, for Lily:
-- "access my tasks, my notes, my wallet, my calendar, so it could do planning for me", "an option to give authorization").
-- Each app is a switch of its own, off until the bot's MAKER turns it on, and only ever for the maker's own profile in use.
-- With it the bot reads that app and adds to it. It never deletes, never rewrites a note, never changes what is already in the
-- Wallet: a program (or somebody who fools it) can't destroy anything. Turned off, it reads nothing from that moment on.
-- Streaks is not here on purpose. Safe to run more than once.
begin;

create table if not exists porch_private.bot_apps (
  bot uuid not null references public.profiles(id) on delete cascade,
  app text not null check (app in ('notes', 'tasks', 'calendar', 'wallet')),
  profile uuid not null references public.profiles(id) on delete cascade,
  given_at timestamptz not null default now(),
  primary key (bot, app)
);
create index if not exists bot_apps_profile_idx on porch_private.bot_apps (profile);
alter table porch_private.bot_apps enable row level security;
revoke all on porch_private.bot_apps from public, anon, authenticated;

/** What your bot may use of the profile you are using now. */
create or replace function public.my_bot_apps(p_bot uuid)
returns text[] language sql stable security definer set search_path = '' as $$
  select coalesce(array_agg(a.app order by a.app), '{}') from porch_private.bot_apps a join public.bots b on b.profile_id = a.bot
   where a.bot = p_bot and b.owner_id = auth.uid() and a.profile = public.me()
$$;
revoke execute on function public.my_bot_apps(uuid) from public, anon;
grant execute on function public.my_bot_apps(uuid) to authenticated;

create or replace function public.set_bot_app(p_bot uuid, p_app text, p_on boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare v_me uuid := public.me();
begin
  if v_me is null or public.is_banned() or not public.owns(v_me)
     or not exists (select 1 from public.bots where profile_id = p_bot and owner_id = auth.uid()) then raise exception 'not_allowed'; end if;
  if p_app is null or p_app not in ('notes', 'tasks', 'calendar', 'wallet') then raise exception 'unknown app'; end if;
  if coalesce(p_on, false) then
    insert into porch_private.bot_apps (bot, app, profile) values (p_bot, p_app, v_me) on conflict (bot, app) do update set profile = excluded.profile, given_at = now();
  else delete from porch_private.bot_apps where bot = p_bot and app = p_app; end if;
end $$;
revoke execute on function public.set_bot_app(uuid, text, boolean) from public, anon;
grant execute on function public.set_bot_app(uuid, text, boolean) to authenticated;

/** Whose app the bot behind this key may use; it must still be its maker's own profile. */
create or replace function porch_private.bot_app_of(p_bot uuid, p_app text)
returns uuid language plpgsql stable security definer set search_path = '' as $$
declare v uuid;
begin
  select a.profile into v from porch_private.bot_apps a join public.bots b on b.profile_id = a.bot
    join public.profile_owners o on o.profile_id = a.profile and o.owner_id = b.owner_id where a.bot = p_bot and a.app = p_app;
  if v is null then raise exception 'not switched on: your maker can let you use % in Porch, Settings, Developer', coalesce(p_app, 'this'); end if;
  return v;
end $$;
revoke execute on function porch_private.bot_app_of(uuid, text) from public, anon, authenticated;

/** Whether something in the calendar falls on this day: the same rules as happensOn in both apps. */
create or replace function porch_private.falls_on(p_start date, p_end date, p_repeat text, d date)
returns boolean language sql immutable set search_path = '' as $$
  select d >= p_start and (d <= coalesce(p_end, p_start) or case p_repeat when 'daily' then true when 'weekdays' then extract(dow from d) < 5
    when 'weekly' then extract(dow from d) = extract(dow from p_start) when 'monthly' then extract(day from d) = extract(day from p_start)
    when 'yearly' then to_char(d, 'MMDD') = to_char(p_start, 'MMDD') else false end)
$$;
revoke execute on function porch_private.falls_on(date, date, text, date) from public, anon, authenticated;

/** The next day of a repeating task: nextDue in both apps. */
create or replace function porch_private.next_due(p_due date, p_repeat text, p_today date)
returns date language plpgsql immutable set search_path = '' as $$
declare v_after date := greatest(p_due, p_today); d date; n int := 0;
begin
  if p_repeat in ('daily', 'weekdays') then
    d := v_after + 1; while p_repeat = 'weekdays' and extract(dow from d) >= 5 loop d := d + 1; end loop; return d;
  elsif p_repeat = 'weekly' then return p_due + 7 * ((v_after - p_due) / 7 + 1);
  elsif p_repeat in ('monthly', 'yearly') then
    loop n := n + case when p_repeat = 'monthly' then 1 else 12 end; d := (p_due + make_interval(months => n))::date; if d > v_after then return d; end if; end loop;
  end if;
  return null;
end $$;
revoke execute on function porch_private.next_due(date, text, date) from public, anon, authenticated;

/** Reads one app. Without p_app: only which ones are switched on. Days are Bangladesh's; at most 62 at once. */
create or replace function public.bot_my_apps(p_key text, p_app text default null, p_from date default null, p_to date default null, p_find text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); p uuid; v_today date := (now() at time zone 'Asia/Dhaka')::date; v_like text := nullif(trim(left(coalesce(p_find, ''), 60)), '');
  a date := coalesce(p_from, case when p_app = 'wallet' then date_trunc('month', v_today)::date else v_today end); z date;
begin
  perform porch_private.bot_slow(v_bot, 'apps', 30);
  if p_app is null then return (select jsonb_build_object('on', coalesce(jsonb_agg(x.app order by x.app), '[]')) from porch_private.bot_apps x where x.bot = v_bot); end if;
  p := porch_private.bot_app_of(v_bot, p_app);
  z := coalesce(p_to, case when p_app = 'wallet' then greatest(v_today, a) else a + 14 end);
  if z < a or z - a > 62 then raise exception 'at most 62 days at once'; end if;
  v_like := '%' || replace(replace(replace(v_like, '\', '\\'), '%', '\%'), '_', '\_') || '%';

  if p_app = 'tasks' then return (
    select jsonb_build_object('today', v_today, 'tasks', coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('id', t.id, 'title', t.title, 'notes', nullif(left(t.notes, 300), ''), 'list', nullif(t.list, ''),
             'due_on', t.due_on, 'due_time', to_char(t.due_time, 'HH24:MI'), 'priority', nullif(t.priority, 0), 'repeat', nullif(t.repeat, 'none'), 'steps', t.steps)) order by t.due_on nulls last, t.due_time nulls last, t.priority desc, t.created_at), '[]'),
           'done_lately', (select count(*) from public.mini_tasks k where k.profile_id = p and k.done and not k.deleted and k.done_at > now() - interval '7 days'))
      from (select * from public.mini_tasks x where x.profile_id = p and not x.deleted and not x.done and (v_like is null or x.title ilike v_like or x.notes ilike v_like)
             order by x.due_on nulls last, x.due_time nulls last, x.priority desc, x.created_at limit 80) t);
  elsif p_app = 'calendar' then return (
    select jsonb_build_object('from', a, 'to', z, 'events', coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('id', e.id, 'day', e.d, 'title', e.title, 'notes', nullif(left(e.notes, 300), ''),
             'from', to_char(e.start_time, 'HH24:MI'), 'to', to_char(e.end_time, 'HH24:MI'), 'repeat', nullif(e.repeat, 'none'))) order by e.d, e.start_time nulls first, e.title), '[]'))
      from (select x.*, g.d::date as d from public.mini_events x cross join generate_series(a::timestamp, z::timestamp, interval '1 day') g(d)
             where x.profile_id = p and not x.deleted and x.starts_on <= z and porch_private.falls_on(x.starts_on, x.ends_on, x.repeat, g.d::date)
               and (v_like is null or x.title ilike v_like or x.notes ilike v_like) order by g.d, x.start_time nulls first, x.title limit 150) e);
  elsif p_app = 'notes' then return (
    -- looking for something: a few, with their words; otherwise the newest with how they begin
    select jsonb_build_object('notes', coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('id', n.id, 'title', nullif(n.title, ''), 'text', nullif(left(n.body, case when v_like is null then 160 else 3000 end), ''),
             'list', case when v_like is null then to_jsonb(jsonb_array_length(n.checklist)) else n.checklist end, 'pinned', nullif(n.pinned, false), 'changed', (n.updated_at at time zone 'Asia/Dhaka')::date)) order by n.pinned desc, n.updated_at desc), '[]'),
           'all', (select count(*) from public.mini_notes k where k.profile_id = p and not k.deleted))
      from (select * from public.mini_notes x where x.profile_id = p and not x.deleted and ((v_like is null and not x.archived) or x.title ilike v_like or x.body ilike v_like or x.checklist::text ilike v_like)
             order by x.pinned desc, x.updated_at desc limit case when v_like is null then 30 else 6 end) n);
  end if;
  return (
    with acc as (select w.*, w.opening + coalesce((select sum(case when e.account_id = w.id then case when e.kind = 'income' then e.amount else -e.amount end else coalesce(e.to_amount, e.amount) end)
                   from public.wallet_entries e where e.profile_id = p and not e.deleted and (e.account_id = w.id or (e.kind = 'transfer' and e.to_account_id = w.id))), 0) as now
                   from public.wallet_accounts w where w.profile_id = p and not w.deleted),
         ent as (select e.*, acc.currency, acc.name as place from public.wallet_entries e join acc on acc.id = e.account_id
                  where e.profile_id = p and not e.deleted and e.happened_on between a and z and (v_like is null or e.note ilike v_like or e.category ilike v_like))
    select jsonb_build_object('from', a, 'to', z,
      'accounts', (select coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('id', x.id, 'name', x.name, 'kind', x.kind, 'has_now', x.now, 'currency', x.currency, 'credit_limit', x.credit_limit, 'pay_by_day', x.due_day)) order by x.created_at), '[]') from acc x where not x.archived),
      'totals', (select coalesce(jsonb_agg(jsonb_build_object('kind', s.kind, 'category', s.category, 'currency', s.currency, 'sum', s.n) order by s.kind, s.n desc), '[]')
                   from (select kind, category, currency, sum(amount) as n from ent where kind <> 'transfer' group by 1, 2, 3) s),
      'entries', (select coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('day', s.happened_on, 'kind', s.kind, 'amount', s.amount, 'currency', s.currency, 'category', nullif(s.category, ''), 'note', nullif(s.note, ''), 'account', s.place)) order by s.happened_on desc, s.created_at desc), '[]')
                    from (select * from ent order by happened_on desc, created_at desc limit 60) s),
      'plans', (select coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object('kind', w.kind, 'name', nullif(w.name, ''), 'amount', w.amount, 'currency', w.currency, 'comes_in', case when w.kind = 'bill' and w.flow = 'income' then true end,
                  'repeats', nullif(w.repeats, 'none'), 'next_on', w.next_on, 'saved_or_paid', nullif(w.saved, 0), 'kept_in', w.account_id, 'note', nullif(w.note, ''))) order by w.next_on nulls last), '[]')
                  from public.wallet_plans w where w.profile_id = p and not w.deleted and not w.done),
      'budgets', (select coalesce(jsonb_agg(jsonb_build_object('category', c.name, 'budget', c.budget)), '[]') from public.wallet_categories c where c.profile_id = p and not c.deleted and not c.hidden and c.budget is not null)));
end $$;
revoke execute on function public.bot_my_apps(text, text, date, date, text) from public;
grant execute on function public.bot_my_apps(text, text, date, date, text) to anon, authenticated;

/** Adds to one app: p_do is 'add'; for tasks and calendar also 'change' (only what is given), for tasks 'done', for notes 'more'
 *  (words or things for a list go at the end). Nothing here deletes, rewrites a note or changes the Wallet's old entries. */
create or replace function public.bot_my_apps_save(p_key text, p_app text, p_do text, p_what jsonb)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare v_bot uuid := public.bot_from_key(p_key); p uuid; v_id uuid := gen_random_uuid(); w jsonb := coalesce(p_what, '{}'); v_today date := (now() at time zone 'Asia/Dhaka')::date;
  t public.mini_tasks; e public.mini_events; n public.mini_notes; v_list jsonb; v_next date; v_acc public.wallet_accounts;
begin
  perform porch_private.bot_slow(v_bot, 'apps saved', 20);
  p := porch_private.bot_app_of(v_bot, p_app);
  if jsonb_typeof(w) <> 'object' then raise exception 'p_what must be an object'; end if;
  if (select d.n from porch_private.bot_days d where d.bot = v_bot and d.what = 'apps saved' and d.day = v_today) > 200 then raise exception 'enough for today: at most 200 a day'; end if;

  if p_app = 'tasks' and p_do = 'add' then
    insert into public.mini_tasks (id, profile_id, title, notes, due_on, due_time, priority, repeat, steps) values (v_id, p, left(trim(coalesce(w ->> 'title', '')), 300), left(coalesce(w ->> 'notes', ''), 2000),
      coalesce((w ->> 'due_on')::date, case when coalesce(w ->> 'repeat', 'none') <> 'none' or w ->> 'due_time' is not null then v_today end), (w ->> 'due_time')::time, coalesce((w ->> 'priority')::smallint, 0), coalesce(w ->> 'repeat', 'none'),
      (select jsonb_agg(jsonb_build_object('t', left(s.v, 200), 'd', false)) from (select v from jsonb_array_elements_text(case when jsonb_typeof(w -> 'steps') = 'array' then w -> 'steps' else '[]' end) v limit 50) s));
  elsif p_app = 'tasks' and p_do in ('change', 'done') then
    select * into t from public.mini_tasks x where x.id = (w ->> 'id')::uuid and x.profile_id = p and not x.deleted for update;
    if t.id is null then raise exception 'no such task'; end if; v_id := t.id;
    if p_do = 'change' then
      update public.mini_tasks set title = coalesce(nullif(left(trim(w ->> 'title'), 300), ''), title), notes = case when w ->> 'notes' is not null then left(w ->> 'notes', 2000) else notes end, due_on = coalesce((w ->> 'due_on')::date, due_on),
        due_time = coalesce((w ->> 'due_time')::time, due_time), priority = coalesce((w ->> 'priority')::smallint, priority), repeat = coalesce(w ->> 'repeat', repeat) where id = t.id;
    elsif not t.done then
      update public.mini_tasks set done = true, done_at = now(), repeat = 'none' where id = t.id;
      v_next := porch_private.next_due(coalesce(t.due_on, v_today), t.repeat, v_today);   -- ticked() in both apps: the next one is a new row
      if v_next is not null then
        insert into public.mini_tasks (id, profile_id, title, notes, list, due_on, due_time, priority, repeat, steps)
        values (gen_random_uuid(), p, t.title, t.notes, t.list, v_next, t.due_time, t.priority, t.repeat, (select jsonb_agg(s || '{"d": false}') from jsonb_array_elements(case when jsonb_typeof(t.steps) = 'array' then t.steps else '[]' end) s));
      end if;
    end if;
    return jsonb_strip_nulls(jsonb_build_object('id', v_id, 'next_on', v_next));
  elsif p_app = 'calendar' and p_do = 'add' then
    insert into public.mini_events (id, profile_id, title, notes, starts_on, ends_on, start_time, end_time, repeat, remind_min) values (v_id, p, left(trim(coalesce(w ->> 'title', '')), 200), left(coalesce(w ->> 'notes', ''), 2000),
      coalesce((w ->> 'starts_on')::date, v_today), (w ->> 'ends_on')::date, (w ->> 'start_time')::time, (w ->> 'end_time')::time, coalesce(w ->> 'repeat', 'none'), (w ->> 'remind_min')::int);
  elsif p_app = 'calendar' and p_do = 'change' then
    select * into e from public.mini_events x where x.id = (w ->> 'id')::uuid and x.profile_id = p and not x.deleted for update;
    if e.id is null then raise exception 'no such event'; end if; v_id := e.id;
    update public.mini_events set title = coalesce(nullif(left(trim(w ->> 'title'), 200), ''), title), notes = case when w ->> 'notes' is not null then left(w ->> 'notes', 2000) else notes end, starts_on = coalesce((w ->> 'starts_on')::date, starts_on),
      -- moved to another day: an event of several days stays as long as it was
      ends_on = case when w ->> 'ends_on' is not null then (w ->> 'ends_on')::date when w ->> 'starts_on' is not null then ends_on + ((w ->> 'starts_on')::date - starts_on) else ends_on end,
      start_time = coalesce((w ->> 'start_time')::time, start_time), end_time = coalesce((w ->> 'end_time')::time, end_time), repeat = coalesce(w ->> 'repeat', repeat) where id = e.id;
  elsif p_app = 'notes' and p_do in ('add', 'more') then
    select jsonb_agg(jsonb_build_object('t', left(s.v, 500), 'd', false)) into v_list from (select v from jsonb_array_elements_text(case when jsonb_typeof(w -> 'list') = 'array' then w -> 'list' else '[]' end) v where trim(v) <> '' limit 100) s;
    if v_list is null and trim(coalesce(w ->> 'text', '') || coalesce(w ->> 'title', '')) = '' then raise exception 'nothing to write'; end if;
    if p_do = 'add' then
      insert into public.mini_notes (id, profile_id, title, body, checklist) values (v_id, p, left(coalesce(w ->> 'title', ''), 200), left(coalesce(w ->> 'text', ''), 20000), v_list);
    else
      select * into n from public.mini_notes x where x.id = (w ->> 'id')::uuid and x.profile_id = p and not x.deleted for update;
      if n.id is null then raise exception 'no such note'; end if; v_id := n.id;
      -- a note is either words or a list: what comes is made to fit it
      if n.checklist is not null then
        update public.mini_notes set checklist = n.checklist || coalesce(v_list, jsonb_build_array(jsonb_build_object('t', left(w ->> 'text', 500), 'd', false))) where id = n.id;
      else
        update public.mini_notes set body = n.body || case when n.body = '' then '' else chr(10) end || coalesce(nullif(w ->> 'text', ''), (select string_agg('- ' || (i ->> 't'), chr(10)) from jsonb_array_elements(v_list) i)) where id = n.id;
      end if;
    end if;
  elsif p_app = 'wallet' and p_do = 'add' then
    if w ->> 'kind' is null or w ->> 'kind' not in ('expense', 'income') then raise exception 'kind is expense or income'; end if;
    select * into v_acc from public.wallet_accounts x where x.profile_id = p and not x.deleted and not x.archived and (x.id::text = w ->> 'account' or lower(x.name) = lower(trim(w ->> 'account'))) order by x.created_at limit 1;
    if v_acc.id is null then raise exception 'no such account'; end if;
    insert into public.wallet_entries (id, profile_id, account_id, kind, amount, category, note, happened_on)
    values (v_id, p, v_acc.id, w ->> 'kind', round((w ->> 'amount')::numeric, 2), left(coalesce(nullif(trim(w ->> 'category'), ''), 'Other'), 40), left(coalesce(w ->> 'note', ''), 300), coalesce((w ->> 'day')::date, v_today));
    return jsonb_build_object('id', v_id, 'account', v_acc.name, 'currency', v_acc.currency);
  else raise exception 'bots cannot do that here'; end if;
  return jsonb_build_object('id', v_id);
end $$;
revoke execute on function public.bot_my_apps_save(text, text, text, jsonb) from public;
grant execute on function public.bot_my_apps_save(text, text, text, jsonb) to anon, authenticated;

notify pgrst, 'reload schema';
commit;
