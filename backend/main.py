from __future__ import annotations

import json
from pathlib import Path
from typing import AsyncIterator

from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse, StreamingResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field

from backend.llm import public_model_status
from backend.orchestrator import AgentOrchestrator
from backend.patch_manager import apply_draft, create_draft
from backend.storage import init_db, save_run

ROOT = Path(__file__).resolve().parents[1]
app = FastAPI(title="Biggoj Agent API", version="0.2.0")
app.mount("/assets", StaticFiles(directory=ROOT / "assets"), name="assets")
agent = AgentOrchestrator()


class RunRequest(BaseModel):
    prompt: str = Field(min_length=1, max_length=8000)


class PatchDraftRequest(BaseModel):
    path: str = Field(min_length=1, max_length=240)
    content: str = Field(max_length=500000)


class PatchApplyRequest(BaseModel):
    draft_id: str
    approved: bool = False


@app.on_event("startup")
async def startup():
    init_db()


@app.get("/")
async def home():
    return FileResponse(ROOT / "index.html")


@app.get("/api/health")
async def health():
    return {
        "ok": True,
        "service": "biggoj",
        "mode": "ollama-optional-with-rule-based-fallback",
        "model": public_model_status(),
    }


@app.post("/api/run/stream")
async def run_stream(request: RunRequest):
    async def events() -> AsyncIterator[str]:
        final = None
        try:
            async for event in agent.run(request.prompt):
                if event["type"] == "result":
                    final = event["data"]
                yield "data: " + json.dumps(event, ensure_ascii=False) + "\n\n"
            if final:
                save_run(request.prompt, final)
        except Exception as exc:
            yield "data: " + json.dumps(
                {"type": "error", "message": str(exc)}, ensure_ascii=False
            ) + "\n\n"

    return StreamingResponse(
        events(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )


@app.post("/api/patch/draft")
async def patch_draft(request: PatchDraftRequest):
    try:
        return create_draft(request.path, request.content)
    except (ValueError, OSError) as exc:
        raise HTTPException(status_code=400, detail=str(exc))


@app.post("/api/patch/apply")
async def patch_apply(request: PatchApplyRequest):
    try:
        return apply_draft(request.draft_id, request.approved)
    except PermissionError as exc:
        raise HTTPException(status_code=403, detail=str(exc))
    except (ValueError, FileNotFoundError, OSError) as exc:
        raise HTTPException(status_code=400, detail=str(exc))
