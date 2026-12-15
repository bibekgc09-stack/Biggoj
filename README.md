# Biggoj Agent

Android-friendly, local-first coding and research agent starter.

## Current scope
- Responsive prompt workspace with live Server-Sent Events (SSE) activity.
- Python FastAPI controller and bounded task loop (maximum 5 iterations, 35-second budget).
- Optional public GitHub repository search for research-oriented prompts.
- SQLite run history.
- Safe patch draft/apply service restricted to workspace/projects; applying requires explicit approval and creates a backup.
- MCP integration boundary documented separately; no tools are executed automatically.
- No paid API key is required for this starter.

**Honesty note:** the current orchestrator is deterministic and rule-based. It demonstrates task planning, bounded iterations, research lookup and traceable output. It is not yet an LLM-powered autonomous coder.

## Run locally
Python 3.10+ recommended.

    python -m venv .venv
    # Windows: .venv\\Scripts\\activate
    # macOS/Linux/Android Termux: source .venv/bin/activate
    pip install -r requirements.txt
    uvicorn backend.main:app --host 127.0.0.1 --port 8000

Open http://127.0.0.1:8000. On Android, Termux can run the backend; keep the process active while testing. Binding to 127.0.0.1 keeps this unauthenticated prototype local. Do not expose it to the public internet.

## Architecture
Browser UI -> POST /api/run/stream (SSE) -> FastAPI -> bounded AgentOrchestrator -> GitHub Research adapter / SQLite / MCP boundary.
Patch API -> safe workspace-only draft -> explicit approved apply -> backup + atomic file replace.

## Patch API
- POST /api/patch/draft with JSON { "path":"src/example.py", "content":"..." } creates a diff draft under data/patches.
- POST /api/patch/apply with JSON { "draft_id":"<returned-id>", "approved":true } applies it only inside workspace/projects and backs up an existing file.
- Allowed file extensions are intentionally limited. No shell commands or arbitrary code execution are performed.

## Project layout
- backend/main.py: FastAPI routes and SSE
- backend/orchestrator.py: bounded planning/review loop
- backend/research.py: public GitHub repository research
- backend/storage.py: SQLite history
- backend/patch_manager.py: safe patch drafts and explicit apply
- mcp/README.md: MCP integration and approval policy
- assets/: responsive frontend

## Safety and limitations
- Research results are references, not proof of quality or license compatibility. Check each source license before reuse.
- Patch application is limited to workspace/projects, not the running source tree.
- No arbitrary shell commands, automatic code execution, or unreviewed source overwrites.
- Configure model providers and MCP servers later, with server-side secrets and explicit permission checks.
- Free public APIs can impose rate limits and availability changes.
