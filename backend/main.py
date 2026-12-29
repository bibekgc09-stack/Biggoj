from __future__ import annotations
import json
import os
from pathlib import Path
from typing import AsyncIterator
from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse, StreamingResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, Field

from backend.agent_runtime import AgentRuntime, AgentTool
from backend.llm_provider import ProviderError, provider_from_env
from backend.mcp_registry import MCPConfigError, MCPToolBridge
from backend.orchestrator import AgentOrchestrator
from backend.storage import init_db, save_run
from backend.patch_manager import create_draft, apply_draft
from backend.tools import web_search, github_search
from backend.workspace_tools import (
    workspace_import_github, workspace_git_status, workspace_list, workspace_read,
    workspace_search, workspace_create_draft, workspace_run_checks,
)
from backend.tunnel_manager import quick_tunnel

ROOT = Path(__file__).resolve().parents[1]
app = FastAPI(title="Biggoj Agent API", version="0.6.0")
app.mount("/assets", StaticFiles(directory=ROOT / "assets"), name="assets")
legacy_agent = AgentOrchestrator()

class RunRequest(BaseModel):
    prompt: str = Field(min_length=1, max_length=8000)

class PatchDraftRequest(BaseModel):
    path: str = Field(min_length=1, max_length=240)
    content: str = Field(max_length=500000)

class PatchApplyRequest(BaseModel):
    draft_id: str
    approved: bool = False

class TunnelApprovalRequest(BaseModel):
    approved: bool = False

@app.on_event("startup")
async def startup():
    init_db()

@app.get("/")
async def home():
    return FileResponse(ROOT / "index.html")

@app.get("/api/health")
async def health():
    configured_mcp = bool(os.getenv("BIGGOJ_MCP_SERVERS_JSON", "").strip())
    return {
        "ok": True, "service": "biggoj",
         "mode": "provider-agent" if ((os.getenv("BIGGOJ_PROVIDER", "anthropic").lower() == "ollama" and os.getenv("OLLAMA_BASE_URL")) or os.getenv("ANTHROPIC_API_KEY")) else "provider-key-required",
        "provider": os.getenv("BIGGOJ_PROVIDER", "anthropic").lower(),
        "model": os.getenv("OLLAMA_MODEL", "opus-agent") if os.getenv("BIGGOJ_PROVIDER", "anthropic").lower() == "ollama" else os.getenv("BIGGOJ_MODEL", "auto"),
        "mcp_configured": configured_mcp,
        "workspace_root": "workspace/projects",
        "self_planning": True,
        "public_tunnel_enabled": os.getenv("BIGGOJ_ENABLE_PUBLIC_TUNNEL", "").lower() in {"1", "true", "yes"},
        "repository_import": "public-github-only",
    }

@app.post("/api/run/stream")
async def run_stream(request: RunRequest):
    async def events() -> AsyncIterator[str]:
        final = None
        try:
            async for event in legacy_agent.run(request.prompt):
                if event.get("type") == "result":
                    final = event.get("data")
                yield "data: " + json.dumps(event, ensure_ascii=False) + "\n\n"
            if final:
                save_run(request.prompt, final)
        except Exception as exc:
            yield "data: " + json.dumps({"type": "error", "message": str(exc)}, ensure_ascii=False) + "\n\n"
    return StreamingResponse(events(), media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"})

@app.post("/api/agent/run/stream")
async def agent_run_stream(request: RunRequest):
    try:
        provider = provider_from_env()
    except ProviderError as exc:
        raise HTTPException(status_code=503, detail=str(exc))

    async def events() -> AsyncIterator[str]:
        final = None
        try:
            async with MCPToolBridge() as mcp_bridge:
                tools = [
                    AgentTool("web_search", "Search the public web for current information. Read-only.", {
                        "type": "object", "properties": {"query": {"type": "string"}},
                        "required": ["query"], "additionalProperties": False
                    }, web_search),
                    AgentTool("github_repo_search", "Search public GitHub repositories relevant to the task. Read-only.", {
                        "type": "object", "properties": {"query": {"type": "string"}},
                        "required": ["query"], "additionalProperties": False
                    }, github_search),
                    AgentTool("workspace_import_github", "Import a public GitHub repository into an isolated project workspace before inspecting or coding it. Never overwrite an existing workspace project.", {
                        "type": "object", "properties": {"project": {"type": "string"}, "repository": {"type": "string"}, "branch": {"type": "string"}},
                        "required": ["project", "repository"], "additionalProperties": False
                    }, workspace_import_github),
                    AgentTool("workspace_git_status", "Inspect Git branch and changed-file status for an imported project.", {
                        "type": "object", "properties": {"project": {"type": "string"}},
                        "required": ["project"], "additionalProperties": False
                    }, workspace_git_status),
                    AgentTool("workspace_list", "List files and folders in a named project workspace.", {
                        "type": "object", "properties": {"project": {"type": "string"}, "path": {"type": "string"}},
                        "required": ["project"], "additionalProperties": False
                    }, workspace_list),
                    AgentTool("workspace_read", "Read a text file from a project workspace.", {
                        "type": "object", "properties": {"project": {"type": "string"}, "path": {"type": "string"}},
                        "required": ["project", "path"], "additionalProperties": False
                    }, workspace_read),
                    AgentTool("workspace_search", "Search text across files in a project workspace.", {
                        "type": "object", "properties": {"project": {"type": "string"}, "query": {"type": "string"}},
                        "required": ["project", "query"], "additionalProperties": False
                    }, workspace_search),
                    AgentTool("workspace_create_draft", "Create a code-change draft in the project workspace. Does not apply it; user approval is required.", {
                        "type": "object", "properties": {"project": {"type": "string"}, "path": {"type": "string"}, "content": {"type": "string"}},
                        "required": ["project", "path", "content"], "additionalProperties": False
                    }, workspace_create_draft),
                    AgentTool("workspace_run_checks", "Run only predefined Python unittest or compile checks in a project workspace.", {
                        "type": "object", "properties": {"project": {"type": "string"}, "mode": {"type": "string", "enum": ["python", "compile"]}},
                        "required": ["project", "mode"], "additionalProperties": False
                    }, workspace_run_checks),
                    AgentTool("request_public_tunnel", "Request a public Cloudflare Quick Tunnel to preview the Biggoj server. The user must approve the public exposure in the app before it starts.", {
                        "type": "object", "properties": {}, "additionalProperties": False
                    }, lambda _: _tunnel_request()),
                ]
                tools.extend(mcp_bridge.agent_tools())
                runtime = AgentRuntime(provider, tools=tools, max_steps=14, max_tokens=4096)
                yield "data: " + json.dumps({
                    "type": "step", "title": "Tools ready",
                    "detail": f"{len(tools)} tools available; {len(mcp_bridge.agent_tools())} from MCP."
                }, ensure_ascii=False) + "\n\n"
                async for event in runtime.run(request.prompt):
                    if event.get("type") == "result":
                        final = event.get("data")
                    yield "data: " + json.dumps(event, ensure_ascii=False) + "\n\n"
            if final:
                save_run(request.prompt, final)
        except MCPConfigError as exc:
            yield "data: " + json.dumps({"type": "error", "message": str(exc)}, ensure_ascii=False) + "\n\n"
        except Exception as exc:
            yield "data: " + json.dumps({"type": "error", "message": f"{type(exc).__name__}: {exc}"}, ensure_ascii=False) + "\n\n"
    return StreamingResponse(events(), media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"})

async def _tunnel_request():
    return {"tunnel_approval_required": True, "port": 8000,
            "message": "A public tunnel exposes this app to the internet. Ask the user to approve it in the app before starting."}

@app.post("/api/tunnel/start")
async def tunnel_start(request: TunnelApprovalRequest):
    try:
        return quick_tunnel.start(approved=request.approved)
    except PermissionError as exc:
        raise HTTPException(status_code=403, detail=str(exc))
    except (RuntimeError, TimeoutError) as exc:
        raise HTTPException(status_code=503, detail=str(exc))

@app.post("/api/tunnel/stop")
async def tunnel_stop():
    return quick_tunnel.stop()

@app.get("/api/tunnel/status")
async def tunnel_status():
    return quick_tunnel.status()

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
