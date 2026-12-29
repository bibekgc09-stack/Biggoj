"""Cost-aware model selection; no local weights or GPU required."""
from __future__ import annotations
import os

OPUS_MODEL = "claude-opus-5-6"
SONNET_MODEL = "claude-sonnet-5-6"

def choose_model(task: str) -> str:
    pinned = os.getenv("BIGGOJ_MODEL", "").strip()
    if pinned:
        return pinned
    text = (task or "").lower()
    hard_signals = (
        "architect", "refactor", "debug", "root cause", "security audit",
        "large codebase", "multi-file", "migration", "design the system",
        "complex", "production", "review the entire", "fix the whole",
    )
    return OPUS_MODEL if any(signal in text for signal in hard_signals) else SONNET_MODEL
