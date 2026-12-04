from pathlib import Path
import json
import re
import sqlite3


project = Path(__file__).resolve().parents[2]
source = project / "src/com/mokui/buplife/personal"

# SQL used by the recovered LedgerDb and EventStore at the SQLite boundary.
LEDGER_QUERY = "SELECT COALESCE(SUM(amount_cents), 0) FROM entries WHERE type = ? AND date >= ? AND date < ?"
AGENDA_SCHEMA = (
    "CREATE TABLE events (_id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,date TEXT NOT NULL,"
    "start TEXT,end TEXT,place TEXT,note TEXT,remind INTEGER NOT NULL DEFAULT 0)"
)


def create_from_java(db, file):
    content = (source / file).read_text(encoding="utf-8")
    names = dict(re.findall(r'private static final String (\w+) = "([\w_]+)";', content))
    for expression in re.findall(r"db\.execSQL\((.*?)\);", content, re.S):
        parts = re.findall(r'"(?:[^"\\]|\\.)*"|\w+', expression)
        sql = "".join(json.loads(part) if part.startswith('"') else names[part] for part in parts)
        db.execute(sql)


with sqlite3.connect(":memory:") as db:
    db.execute("CREATE TABLE entries (type TEXT, date TEXT, amount_cents INTEGER)")
    db.executemany("INSERT INTO entries VALUES (?,?,?)", [
        ("expense", "2026-11-30", 700), ("expense", "2026-12-01", 500),
        ("expense", "2026-12-04", 1000), ("income", "2026-12-04", 8000),
        ("expense", "2027-01-01", 400),
    ])
    assert db.execute(LEDGER_QUERY, ("expense", "2026-12-04", "2026-12-05")).fetchone()[0] == 1000
    assert db.execute(LEDGER_QUERY, ("expense", "2026-12-01", "2027-01-01")).fetchone()[0] == 1500
    db.commit()
    print("PASS ledger query fixture uses inclusive start, exclusive end and expense type")

    db.execute(AGENDA_SCHEMA)
    create_from_java(db, "ExpensePlanStore.java")
    db.execute("INSERT INTO life_expense_plan VALUES (1,'Internet',2500,31,'09:00',1)")
    db.execute("INSERT INTO events (_id,title,date,start,remind) VALUES (1,'Internet','2027-02-28','09:00',10)")
    db.execute("INSERT INTO life_expense_occurrence VALUES (1,'2027-02',1)")
    db.commit()
    try:
        with db:
            db.execute("INSERT INTO events (_id,title,date) VALUES (2,'Duplicate','2027-02-28')")
            db.execute("INSERT INTO life_expense_occurrence VALUES (1,'2027-02',2)")
    except sqlite3.IntegrityError:
        pass
    else:
        raise AssertionError("Duplicate link should have failed")
    assert db.execute("SELECT _id,date,remind FROM events").fetchall() == [(1, "2027-02-28", 10)]
    print("PASS recurring plan shares the agenda database and unique month links roll back together")

    create_from_java(db, "SportStore.java")
    db.executemany("INSERT INTO workout (day,kind,minutes,note) VALUES (?,?,?,?)", [
        ("2026-11-29", "run", 60, "previous week"), ("2026-11-30", "run", 20, ""),
        ("2026-12-06", "walk", 40, ""), ("2026-12-07", "run", 35, "next week"),
    ])
    query = "SELECT minutes FROM workout WHERE day>=? AND day<? ORDER BY day DESC,_id DESC"
    assert db.execute(query, ("2026-11-30", "2026-12-07")).fetchall() == [(40,), (20,)]
    db.execute("UPDATE workout SET minutes=25 WHERE _id=2")
    assert db.execute(query, ("2026-11-30", "2026-12-07")).fetchall() == [(40,), (25,)]
    db.execute("DELETE FROM workout WHERE _id=2")
    assert db.execute(query, ("2026-11-30", "2026-12-07")).fetchall() == [(40,)]
    print("PASS workout records can be edited/deleted and week windows exclude both adjacent weeks")
