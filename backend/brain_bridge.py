from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field
from typing import Any, Dict, List, Optional
import time
import urllib.request
import urllib.parse
import json
import re

app = FastAPI(title="BSL AI Agent Brain & MCP Bridge", version="1.0.0")


class PlanRequest(BaseModel):
    goal: str
    current_url: Optional[str] = None
    dom_summary: Optional[str] = None
    max_steps: int = Field(default=6, ge=1, le=12)


class VerifyRequest(BaseModel):
    goal: str
    step_action: str
    tool_result: Dict[str, Any]
    url_after: Optional[str] = None


def _extract_search_query(goal: str) -> str:
    cleaned = re.sub(r"https?://\S+", "", goal).strip()
    cleaned = re.sub(r"\b(open|search|find|go to|browse|check|look up|khole|dhundo)\b", "", cleaned, flags=re.I)
    return re.sub(r"\s+", " ", cleaned).strip()


def quick_web_research(query: str, limit: int = 4) -> List[Dict[str, str]]:
    q = urllib.parse.quote_plus(query.strip())
    url = f"https://api.duckduckgo.com/?q={q}&format=json&no_html=1&skip_disambig=1"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "BSL-AI-Agent/1.0"})
        with urllib.request.urlopen(req, timeout=7) as resp:
            data = json.loads(resp.read().decode("utf-8", errors="ignore"))
        out: List[Dict[str, str]] = []
        if data.get("AbstractText"):
            out.append({
                "title": data.get("Heading") or query,
                "snippet": data["AbstractText"][:400],
                "url": data.get("AbstractURL") or "",
            })
        for item in (data.get("RelatedTopics") or [])[:limit]:
            if isinstance(item, dict) and item.get("Text"):
                out.append({
                    "title": item["Text"][:70],
                    "snippet": item["Text"][:280],
                    "url": item.get("FirstURL", ""),
                })
        return out[:limit]
    except Exception as exc:
        return [{"title": "Research fallback", "snippet": str(exc), "url": ""}]


@app.get("/health")
def health() -> Dict[str, Any]:
    return {"status": "ok", "engine": "bsl-brain-4gb-lite", "ts": int(time.time())}


@app.post("/research")
def research(payload: Dict[str, Any]) -> Dict[str, Any]:
    query = str(payload.get("query") or "").strip()
    if not query:
        raise HTTPException(status_code=400, detail="query is required")
    return {"query": query, "results": quick_web_research(query)}


@app.post("/agent/plan")
def agent_plan(req: PlanRequest) -> Dict[str, Any]:
    goal = req.goal.strip()
    steps: List[Dict[str, Any]] = []
    url_match = re.search(r"https?://\S+", goal)
    domain_match = re.search(r"\b([a-zA-Z0-9-]+\.(?:com|org|net|io|in|ai|dev|co)(?:/\S*)?)\b", goal)

    if url_match:
        target_url = url_match.group(0)
        steps.append({"step": 1, "phase": "Plan", "tool": "navigate_url", "args": {"url": target_url}})
    elif domain_match:
        target_url = f"https://{domain_match.group(1)}"
        steps.append({"step": 1, "phase": "Plan", "tool": "navigate_url", "args": {"url": target_url}})
    else:
        search_q = _extract_search_query(goal) or goal
        search_url = f"https://lite.duckduckgo.com/lite/?q={urllib.parse.quote_plus(search_q)}"
        steps.append({"step": 1, "phase": "Plan", "tool": "navigate_url", "args": {"url": search_url}})

    steps.append({"step": len(steps) + 1, "phase": "Execute", "tool": "get_interactive_elements", "args": {"limit": 20}})
    steps.append({"step": len(steps) + 1, "phase": "Observe", "tool": "extract_page_summary", "args": {"max_chars": 1800}})
    return {"goal": goal, "steps": steps[: req.max_steps]}


@app.post("/agent/verify")
def agent_verify(req: VerifyRequest) -> Dict[str, Any]:
    ok = bool(req.tool_result.get("ok", False))
    return {
        "verified": ok,
        "should_retry_with_fallback": not ok,
        "next_suggestion": "Proceed to next step" if ok else "Use text/scroll fallback and retry.",
    }
