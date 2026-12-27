"""Three local psql sessions on a disposable clone of the seeded run.sh database."""
import os
from pathlib import Path
import subprocess
import sys
import time
import uuid

if os.environ.get("PGHOST") and not os.environ["PGHOST"].startswith("/"):
    raise SystemExit("Use a local PostgreSQL socket for the commit-order tests")

database = "porch_cursor_" + uuid.uuid4().hex[:12]
sessions = []


def session():
    proc = subprocess.Popen(
        ["psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-d", database],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True,
    )
    sessions.append(proc)

    def query(sql):
        proc.stdin.write(sql + "\n\\echo --done--\n")
        proc.stdin.flush()
        lines = []
        for line in proc.stdout:
            if line.rstrip() == "--done--":
                return lines
            lines.append(line.strip())
        raise RuntimeError("Local bot fixture failed, output omitted to keep test credentials private")

    query("set lock_timeout='2s'; set statement_timeout='8s';")
    return query


def run():
    reader, first, second = session(), session(), session()
    reader(r"""
        begin;
        select id as who from auth.users where email='bob@test' \gset
        select id as other from public.profiles where username='alice' \gset
        select set_config('request.jwt.claim.sub', :'who', true);
        set local role authenticated;
        select public.create_bot('commitorderbot','Sample') as made \gset
        select (:'made'::jsonb)->>'profile_id' as bot, (:'made'::jsonb)->>'key' as k \gset
        select public.create_group('Fixture A', array[:'other', :'bot']::uuid[]);
        select public.create_group('Fixture B', array[:'other', :'bot']::uuid[]);
        commit;
        select public.bot_updates(:'k')->>'next' as cur \gset
    """)
    for writer in (first, second):
        writer(r"""
            select id as bot from public.profiles where username='commitorderbot' \gset
            select id as a from public.profiles where username='alice' \gset
            select id as b from public.profiles where username='bob' \gset
            select id as ga from public.chats where name='Fixture A' \gset
            select id as gb from public.chats where name='Fixture B' \gset
        """)

    def poll():
        return reader(r"""
            select public.bot_updates(:'k', :'cur') as u \gset
            select :'u'::jsonb->>'next' as cur \gset
            select jsonb_array_length(:'u'::jsonb->'updates')||'/'||(:'u'::jsonb->>'more');
        """)[-1]

    def event(person):
        return f"select porch_private.bot_event(:'bot','follow',:'{person}');"

    def message(person):
        return f"insert into public.messages(chat_id,sender_id,body) values (:'g{person}',:'{person}','fixture');"

    assert poll() == "0/false"
    failures = []
    for label, write in [("B35", event), ("B36", message)]:
        first("begin;" + write("a"))
        second(write("b"))
        if label == "B36":
            time.sleep(11)  # Exceed the former ten-second snapshot cutoff.
        earlier = poll()
        first("commit;")
        if (earlier, poll(), poll()) != ("1/false", "1/false", "0/false"):
            failures.append(label)

    first("begin; select pg_current_xact_id();")
    second(message("b"))
    if poll() != "1/false":
        failures.append("B37")
    first("rollback;")
    assert not failures, failures
    print("B35, B36 and B37 passed")


subprocess.run(["createdb", "-T", sys.argv[1], database], check=True)
try:
    run()
finally:
    for process in sessions:
        process.stdin.close()
        process.wait(timeout=10)
    subprocess.run(["dropdb", database], check=True)
