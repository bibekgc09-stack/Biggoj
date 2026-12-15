from __future__ import annotations
import json
from pathlib import Path
from typing import AsyncIterator
from fastapi import FastAPI
from fastapi.responses import FileResponse, StreamingResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field
from backend.orchestrator import AgentOrchestrator
from backend.storage import init_db, save_run
ROOT = Path(__file__).resolve().parents[1]
app = FastAPI(title="Biggoj Agent API", version="0.1.0")
app.mount("/assets", StaticFiles(directory=ROOT / "assets"), name="assets")
agent = AgentOrchestrator()
class RunRequest(BaseModel):
    prompt: str = Field(min_length=1, max_length=8000)
@app.on_event("startup")
async def startup():
    init_db()
@app.get("/")
async def home():
    return FileResponse(ROOT / "index.html")
@app.get("/api/health")
async def health():
    return {"ok": True, "service": "biggoj", "mode": "local-rule-based-starter"}
@app.post("/api/run/stream")
async def run_stream(request: RunRequest):
    async def events() -> AsyncIterator[str]:
        final = None
        try:
            async for event in agent.run(request.prompt):
                if event["type"] == "result": final = event["data"]
                yield "data: " + json.dumps(event, ensure_ascii=False) + "\n\n"
            if final: save_run(request.prompt, final)
        except Exception as exc:
            yield "data: " + json.dumps({"type":"error","message":str(exc)}, ensure_ascii=False) + "\n\n"
    return StreamingResponse(events(), media_type="text/event-stream", headers={"Cache-Control":"no-cache","X-Accel-Buffering":"no"})
