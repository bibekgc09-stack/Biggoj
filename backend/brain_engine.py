import hashlib
import inspect
import importlib
import json
import os
from pathlib import Path
from typing import Any
from urllib.parse import quote_plus

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
import httpx
from pydantic import BaseModel

app = FastAPI(
    title="Biggoj Knowledge & Brain Engine",
    version="0.2.0",
    description="Web researcher, Python codebase/library reader, optional local Ollama/Llama runner, and MCP endpoint.",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

KNOWLEDGE_STORE = Path(os.getenv("BIGGOJ_KNOWLEDGE_STORE", "biggoj_brain_memory.json"))
OLLAMA_BASE_URL = os.getenv("OLLAMA_BASE_URL", "http://127.0.0.1:11434")
DEFAULT_LOCAL_MODEL = os.getenv("BIGGOJ_LOCAL_MODEL", "llama3.2")


class BrainRequest(BaseModel):
    prompt: str
    mode: str = "auto"  # auto | chat | research | python_reader | browser_agent
    room_id: str = "room_core"
    python_module: str | None = None
    source_url: str | None = None
    use_local_llm: bool = True


class McpToolCall(BaseModel):
    tool: str
    arguments: dict[str, Any] = {}


def load_memory() -> dict[str, Any]:
    if KNOWLEDGE_STORE.exists():
        try:
            return json.loads(KNOWLEDGE_STORE.read_text(encoding="utf-8"))
        except json.JSONDecodeError:
            return {"topics": {}, "history": []}
    return {"topics": {}, "history": []}


def save_memory(memory: dict[str, Any]) -> None:
    KNOWLEDGE_STORE.write_text(
        json.dumps(memory, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )


def inspect_python_target(target: str) -> dict[str, Any]:
    """Reads a Python file path or an installed Python library/module offline."""
    candidate_path = Path(target)
    if candidate_path.exists() and candidate_path.is_file():
        source = candidate_path.read_text(encoding="utf-8", errors="replace")
        lines = source.splitlines()
        return {
            "kind": "file",
            "target": str(candidate_path),
            "line_count": len(lines),
            "preview": "\n".join(lines[:120]),
        }

    module = importlib.import_module(target)
    module_file = getattr(module, "__file__", None)
    doc = inspect.getdoc(module) or ""
    public_attrs = [name for name in dir(module) if not name.startswith("_")][:40]

    file_preview = ""
    if module_file and Path(module_file).exists():
        raw_lines = Path(module_file).read_text(encoding="utf-8", errors="replace").splitlines()
        file_preview = "\n".join(raw_lines[:120])

    return {
        "kind": "module",
        "target": target,
        "module_file": module_file,
        "docstring": doc[:1000],
        "public_symbols": public_attrs,
        "preview": file_preview,
    }


async def fetch_web_knowledge(query: str, source_url: str | None = None) -> dict[str, Any]:
    """Fetches structured knowledge from Wikipedia summary or a direct URL."""
    url = source_url or (
        f"https://en.wikipedia.org/api/rest_v1/page/summary/{quote_plus(query.strip())}"
    )
    async with httpx.AsyncClient(timeout=15.0, follow_redirects=True) as client:
        resp = await client.get(
            url,
            headers={"User-Agent": "BiggojBrainEngine/0.2 (+https://github.com/bibekgc09-stack/Biggoj)"},
        )
        resp.raise_for_status()

    content_type = resp.headers.get("content-type", "")
    if "application/json" in content_type:
        data = resp.json()
        extract = data.get("extract") or json.dumps(data)[:1800]
        title = data.get("title") or query
        resolved_url = data.get("content_urls", {}).get("desktop", {}).get("page") or url
        return {"title": title, "url": resolved_url, "summary": extract}

    cleaned = " ".join(resp.text.split())
    return {"title": query, "url": url, "summary": cleaned[:1800]}


async def ask_local_llama(prompt: str, context: str, model: str = DEFAULT_LOCAL_MODEL) -> str | None:
    """Queries a local Ollama/Llama server if running offline/locally."""
    system_prompt = (
        "You are Biggoj's brain engine. Synthesize web research and offline Python inspection "
        "into clear, structured, actionable answers in the user's language."
    )
    payload = {
        "model": model,
        "messages": [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": f"Context:\n{context}\n\nTask:\n{prompt}"},
        ],
        "stream": False,
    }
    try:
        async with httpx.AsyncClient(timeout=25.0) as client:
            resp = await client.post(f"{OLLAMA_BASE_URL}/api/chat", json=payload)
            if resp.status_code == 200:
                body = resp.json()
                return body.get("message", {}).get("content")
    except httpx.HTTPError:
        return None
    return None


@app.get("/health")
def health() -> dict[str, Any]:
    return {
        "status": "ok",
        "engine": "Biggoj Brain Engine",
        "local_llm_endpoint": OLLAMA_BASE_URL,
        "default_model": DEFAULT_LOCAL_MODEL,
    }


@app.post("/api/brain/run")
async def run_brain(req: BrainRequest) -> dict[str, Any]:
    memory = load_memory()
    web_result: dict[str, Any] | None = None
    py_result: dict[str, Any] | None = None
    errors: list[str] = []

    if req.mode in ("auto", "research", "browser_agent"):
        try:
            web_result = await fetch_web_knowledge(req.prompt, req.source_url)
        except Exception as exc:
            errors.append(f"web_fetch: {exc}")

    module_to_read = req.python_module
    if not module_to_read and req.mode == "python_reader":
        module_to_read = req.prompt.strip().split()[0] if req.prompt.strip() else "inspect"

    if module_to_read:
        try:
            py_result = inspect_python_target(module_to_read)
        except Exception as exc:
            errors.append(f"python_reader: {exc}")

    context_chunks: list[str] = []
    if web_result:
        context_chunks.append(f"[Web: {web_result['title']} ({web_result['url']})]\n{web_result['summary']}")
    if py_result:
        context_chunks.append(
            f"[Python {py_result['kind']}: {py_result['target']}]\n{py_result.get('docstring', '')}\n{py_result.get('preview', '')[:800]}"
        )
    context_text = "\n\n".join(context_chunks) if context_chunks else "No external/Python context fetched."

    llm_reply = await ask_local_llama(req.prompt, context_text) if req.use_local_llm else None

    if llm_reply:
        final_reply = llm_reply
    elif web_result or py_result:
        parts = []
        if web_result:
            parts.append(f"**Web Research ({web_result['title']}):** {web_result['summary']}")
        if py_result:
            parts.append(
                f"**Python Reader (`{py_result['target']}`):** Inspected {py_result['kind']} "
                f"(symbols: {', '.join(py_result.get('public_symbols', [])[:10]) or 'file'}). "
                f"Preview:\n```python\n{py_result.get('preview', '')[:500]}\n```"
            )
        final_reply = "\n\n".join(parts)
    else:
        final_reply = (
            f"Brain received '{req.prompt}' in mode '{req.mode}'. "
            "Connect Ollama/Llama or pass a valid topic/Python module to inspect."
        )

    topic_key = hashlib.sha256(req.prompt.strip().lower().encode("utf-8")).hexdigest()[:16]
    memory["topics"][topic_key] = {
        "prompt": req.prompt,
        "mode": req.mode,
        "web": web_result,
        "python_target": py_result.get("target") if py_result else None,
        "reply_preview": final_reply[:500],
    }
    memory["history"].append({"room_id": req.room_id, "prompt": req.prompt, "mode": req.mode})
    memory["history"] = memory["history"][-100:]
    save_memory(memory)

    return {
        "reply": final_reply,
        "room_id": req.room_id,
        "mode": req.mode,
        "used_local_llm": bool(llm_reply),
        "web_source": web_result,
        "python_inspection": py_result,
        "warnings": errors,
    }


@app.post("/mcp")
async def mcp_endpoint(call: McpToolCall) -> dict[str, Any]:
    if call.tool == "read_python_target":
        target = str(call.arguments.get("target", "inspect"))
        return {"tool": call.tool, "result": inspect_python_target(target)}
    if call.tool == "web_research":
        query = str(call.arguments.get("query", ""))
        source_url = call.arguments.get("source_url")
        if not query and not source_url:
            raise HTTPException(status_code=400, detail="query or source_url is required")
        return {"tool": call.tool, "result": await fetch_web_knowledge(query, source_url)}
    if call.tool == "memory_stats":
        mem = load_memory()
        return {
            "tool": call.tool,
            "result": {
                "learned_topics": len(mem.get("topics", {})),
                "history_count": len(mem.get("history", [])),
            },
        }
    raise HTTPException(status_code=404, detail=f"Unknown MCP tool: {call.tool}")
