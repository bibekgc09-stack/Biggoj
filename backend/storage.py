from __future__ import annotations
import json, sqlite3
from pathlib import Path
from datetime import datetime, timezone
DB_PATH=Path(__file__).resolve().parents[1]/"data"/"biggoj.sqlite3"
def connect():
    DB_PATH.parent.mkdir(parents=True,exist_ok=True)
    db=sqlite3.connect(DB_PATH); db.execute("PRAGMA journal_mode=WAL"); return db
def init_db():
    with connect() as db:
        db.execute("CREATE TABLE IF NOT EXISTS runs (id INTEGER PRIMARY KEY AUTOINCREMENT,prompt TEXT NOT NULL,result_json TEXT NOT NULL,created_at TEXT NOT NULL)")
def save_run(prompt: str,result: dict):
    with connect() as db:
        db.execute("INSERT INTO runs(prompt,result_json,created_at) VALUES(?,?,?)",(prompt,json.dumps(result,ensure_ascii=False),datetime.now(timezone.utc).isoformat()))
