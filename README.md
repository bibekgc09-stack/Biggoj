# Biggoj — Lightweight Web Research Chat

Biggoj is a small Python/FastAPI chat app designed to run without a local LLM, Ollama, Llama, GPU, or model download.

## What it does
- Replies to greetings immediately without making a search request.
- Searches public web engines (DuckDuckGo HTML, Bing HTML, Wikipedia OpenSearch) in parallel when a question needs information.
- Opens a small number of public result pages and extracts readable text.
- Builds a short extractive answer from matching source sentences and displays source links.
- Keeps chat history in SQLite.
- Uses ordinary Python + HTTPX; no heavy AI model is installed or downloaded.

## Run in Termux
    pkg update -y
    pkg install python git -y
    git clone -b feat/local-llm-agent https://github.com/bibekgc09-stack/Biggoj.git
    cd Biggoj
    pip install -r requirements.txt
    python -m uvicorn backend.main:app --host 127.0.0.1 --port 8000

Open http://127.0.0.1:8000 in the phone browser. Keep Termux running.

## How answers work
This version is deliberately lightweight and is not an LLM. It ranks sentences from fetched web pages and search snippets by overlap with the user's question. It can provide source-grounded excerpts and a compact summary, but it cannot reason or paraphrase like ChatGPT. Search providers and websites can rate-limit, block, or change their HTML. If no sources can be fetched, it reports that honestly.

## Browser reader
The public-page reader uses HTTP/HTML extraction by default. Playwright/Chromium is optional and not required for the basic build. Local/private IP addresses and non-http(s) URL schemes are blocked. Login/CAPTCHA restrictions are not bypassed.

## MCP
The Python MCP stdio client remains available through the API status endpoint. MCP servers are separate programs and are not required for basic web search.

## API
- GET /api/health
- GET /api/mcp/status
- GET /api/chat/history
- POST /api/run/stream
- POST /api/patch/draft
- POST /api/patch/apply (requires explicit approval)
