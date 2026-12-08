"""Connect to the Dockerised Postgres from the host machine.

pip install "psycopg[binary]"
"""
import os

import psycopg

DSN = os.getenv("DATABASE_URL", "postgresql://app:secret@localhost:5432/appdb")

with psycopg.connect(DSN) as conn:
    print(conn.execute("select version()").fetchone()[0])
    conn.execute("create table if not exists visits (id serial primary key, at timestamptz default now())")
    conn.execute("insert into visits default values")
    print("visits so far:", conn.execute("select count(*) from visits").fetchone()[0])
