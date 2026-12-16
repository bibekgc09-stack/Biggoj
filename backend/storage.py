from __future__ import annotations

import json
import sqlite3
from pathlib import Path
from datetime import datetime, timezone

DB_PATH = Path(__file__).resolve().parents[1] / "data" / "biggoj.sqlite3"


def connect():
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(DB_PATH)
    db.execute("PRAGMA journal_mode=WAL")
    db.row_factory = sqlite3.Row
    return db


def init_db():
    with connect() as db:
        db.execute(
            """CREATE TABLE IF NOT EXISTS runs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                prompt TEXT NOT NULL,
                result_json TEXT NOT NULL,
                created_at TEXT NOT NULL
            )"""
        )


def save_run(prompt: str, result: dict):
    with connect() as db:
        db.execute(
            "INSERT INTO runs(prompt,result_json,created_at) VALUES(?,?,?)",
            (
                prompt,
                json.dumps(result, ensure_ascii=False),
                datetime.now(timezone.utc).isoformat(),
            ),
        )


def recent_runs(limit: int = 30) -> list[dict]:
    with connect() as db:
        rows = db.execute(
            "SELECT id,prompt,result_json,created_at FROM runs ORDER BY id DESC LIMIT ?",
            (max(1, min(limit, 100)),),
        ).fetchall()
    items = []
    for row in reversed(rows):
        try:
            result = json.loads(row["result_json"])
        except (TypeError, json.JSONDecodeError):
            result = {}
        items.append({
            "id": row["id"],
            "prompt": row["prompt"],
            "answer": result.get("answer", ""),
            "research": result.get("research", []),
            "mode": result.get("mode", "unknown"),
            "created_at": row["created_at"],
        })
    return items
