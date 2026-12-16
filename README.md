# Biggoj — AI Chat, Web Search & Browser Reader

Biggoj is a lightweight, local-first chat assistant built with Python FastAPI.

## Features
- Hindi/English chat room with streaming progress and SQLite chat history.
- Free public DuckDuckGo HTML search adapter (no paid search API key; availability/rate limits are not guaranteed).
- Browser-style page reader: opens selected public result pages and extracts their visible text.
- Uses Playwright Chromium when installed; otherwise falls back to a lightweight HTTP/HTML reader.
- Sends page text and source URLs to optional local Ollama model for grounded answers.
- Shows source links; does not pretend AI reasoning happened when the model is unavailable.
- Existing safe patch draft/apply API remains separate and approval-based.

## Run the chat and search
Python 3.10+ recommended.

    python -m venv .venv
    # Windows: .venv\\Scripts\\activate
    # Linux/macOS/Termux: source .venv/bin/activate
    pip install -r requirements.txt
    uvicorn backend.main:app --host 127.0.0.1 --port 8000

Open http://127.0.0.1:8000. Keep the process running while using the chat.

## Enable the real browser reader (recommended on a computer/server)
The basic HTTP reader works without a browser binary. For JavaScript-rendered pages, install Playwright and Chromium:

    pip install -r requirements-browser.txt
    python -m playwright install chromium

Playwright supports real Chromium/Firefox/WebKit automation; Biggoj currently uses Chromium only for reading public pages. Browser binaries take additional disk space and should be installed on the machine running the backend.

## Enable the AI brain (optional, free local model)
1. Install Ollama on a computer that can run the model.
2. Pull the configured model: `ollama pull qwen2.5-coder:1.5b`.
3. Start Ollama, then start Biggoj.
4. Optional environment variables: `BIGGOJ_MODEL` and `BIGGOJ_OLLAMA_URL`.

A 4 GB Android phone may not have enough memory for both a local model and a full browser. Run the backend, browser and model on a trusted computer/server when possible; use the phone as the chat screen. Keep the services on a private network and do not expose unauthenticated endpoints publicly.

## How it works
Chat UI -> FastAPI -> Python orchestrator -> free web search -> page reader (Playwright or HTTP fallback) -> optional Ollama model -> answer + source links -> SQLite history.

## MCP connections (local stdio)
Biggoj includes a Python MCP stdio client. It can launch configured MCP server commands locally, negotiate the MCP session, discover tools, and call a discovered tool through the internal Python manager.

1. Copy the template `mcp_servers.json` and add server entries under `mcpServers`.
2. Each entry uses a local command array, for example `{"command":["python","/absolute/path/to/server.py"],"env":{}}`.
3. Keep credentials in Termux environment variables, not in the JSON file.
4. Check `GET /api/mcp/status` to see connected servers and discovered tools.

**Important:** MCP is a protocol, not a bundle of tools. A server process must exist and its own runtime/dependencies must be installed. The MCP client code uses Python standard-library subprocess/JSON and adds no MCP SDK dependency. The current chat agent does not yet autonomously choose and invoke arbitrary MCP tools; discovery and the Python call interface are in place. Tool execution needs explicit permission rules before enabling autonomous actions. Remote Streamable HTTP MCP transports are not included in this first implementation.

## API
- `GET /api/health` — backend and model configuration status.
- `GET /api/chat/history` — recent saved messages.
- `POST /api/run/stream` — chat, search, page reading and answer via Server-Sent Events.
- `POST /api/patch/draft` and `POST /api/patch/apply` — approval-based patch workflow.

## Limits and safety
- Public search HTML is not a guaranteed uptime API; providers may block or rate-limit requests.
- The reader is limited to public HTTP/HTTPS pages. Local/private network addresses and non-web URL schemes are blocked.
- Some websites block automation, require login, use CAPTCHAs, or render content in ways the reader cannot access. Biggoj does not bypass these controls.
- The browser currently reads pages; it does not yet click through arbitrary websites, sign in, submit forms, download files, or execute arbitrary code.
- Search snippets/page text are evidence to verify, not a guarantee of truth.
- Ollama/model is optional and not bundled in the repository.
