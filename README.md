# Biggoj — AI Chat + Web Research

Biggoj is a lightweight, local-first chat assistant built with Python FastAPI.

## What works in this starter
- Direct Hindi/English chat room with streaming progress and responsive mobile layout.
- Recent chat history saved in a local SQLite database.
- Free public web search adapter using DuckDuckGo HTML results (no search API key); search availability and rate limits are not guaranteed.
- Source links and snippets are shown with web-backed answers.
- Optional local Ollama model integration for natural-language reasoning and coding answers.
- Transparent fallback: if Ollama is unavailable, Biggoj shows found sources but does not pretend that it performed AI reasoning.
- Existing safe patch draft/apply API remains available separately.

## Run
Python 3.10+ recommended.

    python -m venv .venv
    # Windows: .venv\\Scripts\\activate
    # Linux/macOS/Termux: source .venv/bin/activate
    pip install -r requirements.txt
    uvicorn backend.main:app --host 127.0.0.1 --port 8000

Open http://127.0.0.1:8000. Keep the process running while using the chat. The default bind address is localhost; do not expose this unauthenticated prototype directly to the public internet.

## Enable the AI brain (optional, free local model)
1. Install Ollama on a computer that can run the model.
2. Pull the default model: `ollama pull qwen2.5-coder:1.5b`.
3. Start Ollama, then start Biggoj.
4. Optional environment variables: `BIGGOJ_MODEL` and `BIGGOJ_OLLAMA_URL`.

A 4 GB Android phone may not have enough memory for a local model. In that case, run Ollama on a trusted computer on your private network. Do not expose Ollama to the public internet. Running the model locally avoids per-request API charges, but requires device resources and storage.

## How it works
Chat UI -> FastAPI -> Python orchestrator -> optional public web search -> local Ollama model -> answer + source links -> SQLite chat history.

Python handles HTTP requests, parsing, search orchestration, history, and tools. The language model provides natural-language understanding and synthesis. SQLite stores conversation history; it is not the AI model.

## API
- `GET /api/health` — backend and model configuration status.
- `GET /api/chat/history` — recent saved chat messages.
- `POST /api/run/stream` — chat request, returned as Server-Sent Events.
- `POST /api/patch/draft` and `POST /api/patch/apply` — existing safe, approval-based patch workflow.

## Limitations and safety
- DuckDuckGo HTML search is a free public interface, not a guaranteed uptime API; results can be blocked, rate-limited, incomplete, or stale.
- Search snippets are leads, not proof. Open original pages and verify important facts.
- A local LLM must be installed separately. No AI model is secretly bundled in this repository.
- This prototype does not yet control a full browser, run arbitrary shell commands, or execute generated code.
- Patch apply is restricted to the existing safe workspace and requires explicit approval.
- Keep model endpoints private and never commit credentials or API keys.
