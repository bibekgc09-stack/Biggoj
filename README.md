# Biggoj Agent

Android-friendly, local-first coding and research agent starter.

## Current scope
- Responsive prompt workspace with live Server-Sent Events (SSE) activity.
- Python FastAPI controller and bounded task loop (maximum 5 iterations, 35-second overall budget).
- Optional public GitHub repository search for research-oriented prompts.
- SQLite run history.
- MCP integration boundary documented separately; no tools are executed automatically.
- No paid API key is required for this starter.

**Honesty note:** the current orchestrator is deterministic and rule-based. It demonstrates task planning, bounded iterations, research lookup and traceable output. It is not yet an LLM-powered autonomous coding agent and does not modify project source files automatically.

## Run locally
Python 3.10+ recommended.

    python -m venv .venv
    # Windows: .venv\Scripts\activate
    # macOS/Linux/Android Termux: source .venv/bin/activate
    pip install -r requirements.txt
    uvicorn backend.main:app --host 0.0.0.0 --port 8000

Open http://127.0.0.1:8000 on the same device. From another device on the same Wi-Fi, use the host computer's LAN IP and port 8000. On Android, Termux can run the backend; keep the process active while testing.

## Architecture
Browser UI (HTML/CSS/JS) -> POST /api/run/stream (SSE) -> FastAPI -> AgentOrchestrator -> GitHub Research adapter / SQLite / MCP boundary.

## Project layout
- backend/main.py: FastAPI routes and SSE
- backend/orchestrator.py: bounded plan/review loop
- backend/research.py: public GitHub research
- backend/storage.py: SQLite history
- mcp/README.md: integration and approval policy
- assets/style.css: responsive design system
- assets/app.js: UI and streaming client

## Safety and limitations
- Search results are references, not proof of code quality or license compatibility.
- Check each repository's license before copying code; prefer adapting small patterns with attribution.
- No arbitrary shell commands, automatic code execution, or unreviewed source overwrites.
- Configure model providers and MCP servers later, with server-side secrets and explicit permission checks.
- Free public APIs can impose rate limits and availability changes.
