"""Environment-driven model selection for Anthropic or Kaggle-hosted Ollama."""
from __future__ import annotations
import os
OPUS_MODEL="claude-opus-5-6"
SONNET_MODEL="claude-sonnet-5-6"
def choose_model(task: str) -> str:
    provider=os.getenv("BIGGOJ_PROVIDER","anthropic").strip().lower()
    if provider=="ollama": return os.getenv("OLLAMA_MODEL","opus-agent").strip() or "opus-agent"
    pinned=os.getenv("BIGGOJ_MODEL","").strip()
    if pinned: return pinned
    text=(task or "").lower()
    hard=("architect","refactor","debug","root cause","security audit","large codebase","multi-file",
          "migration","design the system","complex","production","review the entire","fix the whole")
    return OPUS_MODEL if any(x in text for x in hard) else SONNET_MODEL
