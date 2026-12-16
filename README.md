# Biggoj Agent

Android-friendly, local-first coding and research agent starter.

## Current capabilities
- Responsive prompt workspace with live Server-Sent Events (SSE) activity.
- Python FastAPI controller and bounded task loop (maximum 5 iterations, 35-second budget).
- Optional local LLM integration through Ollama's HTTP chat API.
- Default lightweight model: `qwen2.5-coder:1.5b` (change with `BIGGOJ_MODEL`).
- Optional public GitHub repository search for research-oriented prompts.
- SQLite run history.
- Safe patch draft/apply service restricted to `workspace/projects`; applying requires explicit approval and creates a backup.
- MCP integration boundary documented separately; no tools are executed automatically.
- No paid API key is required.

**Honesty note:** Biggoj uses a real local LLM only when an Ollama server is running and the configured model is installed. Otherwise it clearly falls back to its deterministic planner. It does not claim that generated code was executed or applied.

## Run locally
Python 3.10+ recommended.

    python -m venv .venv
    # Windows: .venv\\Scripts\\activate
    # macOS/Linux/Android Termux: source .venv/bin/activate
    pip install -r requirements.txt
    uvicorn backend.main:app --host 127.0.0.1 --port 8000

Open http://127.0.0.1:8000. On Android, Termux can run the backend; keep the process active while testing. Binding to 127.0.0.1 keeps this unauthenticated prototype local. Do not expose it to the public internet.

## Enable local AI (optional)
1. Install Ollama on a computer that can run the model.
2. Pull the default model: `ollama pull qwen2.5-coder:1.5b`.
3. Start Ollama, then start Biggoj.
4. To use a different model, set `BIGGOJ_MODEL`. To use a different Ollama endpoint, set `BIGGOJ_OLLAMA_URL`.

For a 4 GB Android phone, running a model locally may be slow or exceed available memory. Keep the model on a separate trusted computer if needed; expose the Ollama endpoint only on a trusted private network and do not forward it to the public internet. The default endpoint is localhost.

## Architecture
Browser UI -> POST /api/run/stream (SSE) -> FastAPI -> bounded AgentOrchestrator -> optional Ollama / GitHub Research / SQLite / MCP boundary.

Patch API -> safe workspace-only draft -> explicit approved apply -> backup + atomic file replace.

## Patch API
- POST /api/patch/draft with JSON { "path":"src/example.py", "content":"..." } creates a diff draft under data/patches.
- POST /api/patch/apply with JSON { "draft_id":"<returned-id>", "approved":true } applies it only inside workspace/projects and backs up an existing file.

Allowed file extensions are intentionally limited. No shell commands or arbitrary code execution are performed.

## Safety and limitations
- Research results are references, not proof of quality or license compatibility. Check each source license before reuse.
- Patch application is limited to workspace/projects, not the running source tree.
- No arbitrary shell commands, automatic code execution, or unreviewed source overwrites.
- Keep model endpoints private; do not expose unauthenticated services to the public internet.
- Free public APIs can impose rate limits and availability changes.
