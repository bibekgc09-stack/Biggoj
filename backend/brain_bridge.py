from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field
from typing import Any, Dict, List, Optional
import time
import urllib.request
import urllib.parse
import json
import re

app = FastAPI(title="BSL AI Agent Brain & MCP Bridge", version="1.1.0")


class PlanRequest(BaseModel):
    goal: str
    current_url: Optional[str] = None
    dom_summary: Optional[str] = None
    interactive_elements: Optional[List[Dict[str, Any]]] = None
    max_steps: int = Field(default=6, ge=1, le=12)


class VerifyRequest(BaseModel):
    goal: str
    step_action: str
    tool_result: Dict[str, Any]
    url_after: Optional[str] = None
    dom_after: Optional[str] = None


def _extract_search_query(goal: str) -> str:
    cleaned = re.sub(r"https?://\S+", "", goal).strip()
    cleaned = re.sub(
        r"\b(open|search|find|go to|browse|check|look up|khole|dhundo|kholo|dekho|padho|samjho)\b",
        "",
        cleaned,
        flags=re.I,
    )
    return re.sub(r"\s+", " ", cleaned).strip()


def _extract_click_target(goal: str) -> str:
    # Matches phrases like "click on Login", "click Download", "tap Sign up"
    m = re.search(
        r"\b(?:click|tap|press|select)\s+(?:on\s+|the\s+)?([a-zA-Z0-9 _-]{2,40})",
        goal,
        flags=re.I,
    )
    return m.group(1).strip() if m else ""


def _extract_type_intent(goal: str) -> Optional[Dict[str, Any]]:
    # Matches phrases like "type 'hello' in search" or "enter python tutorial in query"
    m = re.search(
        r"\b(?:type|enter|write|fill)\s+[\"']?([^\"']+?)[\"']?\s+(?:in|into)\s+([a-zA-Z0-9 _-]{2,30})",
        goal,
        flags=re.I,
    )
    if m:
        return {"text": m.group(1).strip(), "hint": m.group(2).strip(), "submit": True}
    return None


def quick_web_research(query: str, limit: int = 4) -> List[Dict[str, str]]:
    q = urllib.parse.quote_plus(query.strip())
    url = f"https://api.duckduckgo.com/?q={q}&format=json&no_html=1&skip_disambig=1"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "BSL-AI-Agent/1.1"})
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
    return {"status": "ok", "engine": "bsl-brain-smart-4gb", "ts": int(time.time())}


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
    type_intent = _extract_type_intent(goal)
    click_target = _extract_click_target(goal)

    if url_match:
        steps.append({"step": len(steps) + 1, "phase": "Plan", "tool": "navigate_url", "args": {"url": url_match.group(0)}})
    elif domain_match:
        steps.append({"step": len(steps) + 1, "phase": "Plan", "tool": "navigate_url", "args": {"url": f"https://{domain_match.group(1)}"}})
    elif not req.current_url or req.current_url.startswith("about:blank"):
        search_q = _extract_search_query(goal) or goal
        search_url = f"https://lite.duckduckgo.com/lite/?q={urllib.parse.quote_plus(search_q)}"
        steps.append({"step": len(steps) + 1, "phase": "Plan", "tool": "navigate_url", "args": {"url": search_url}})

    if type_intent:
        steps.append({
            "step": len(steps) + 1,
            "phase": "Execute",
            "tool": "type_text",
            "args": type_intent,
        })

    if click_target:
        steps.append({
            "step": len(steps) + 1,
            "phase": "Execute",
            "tool": "click_element",
            "args": {"text": click_target},
        })

    steps.append({"step": len(steps) + 1, "phase": "Observe", "tool": "get_interactive_elements", "args": {"limit": 24}})
    steps.append({"step": len(steps) + 1, "phase": "Observe", "tool": "extract_page_summary", "args": {"max_chars": 2000}})
    return {"goal": goal, "steps": steps[: req.max_steps]}


@app.post("/agent/verify")
def agent_verify(req: VerifyRequest) -> Dict[str, Any]:
    ok = bool(req.tool_result.get("ok", False))
    dom_len = len((req.dom_after or "").strip())
    has_content = dom_len > 20
    verified = ok and (has_content or req.step_action in {"scroll_page", "press_key", "type_text"})
    return {
        "verified": verified,
        "dom_chars": dom_len,
        "should_retry_with_fallback": not verified,
        "next_suggestion": "Step verified with real DOM state." if verified else "Try scroll or text fallback.",
    }
