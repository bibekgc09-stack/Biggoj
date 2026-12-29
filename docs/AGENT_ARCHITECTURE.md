# Biggoj agent architecture

Biggoj uses a server-side model provider, bounded tool loop, and a streaming chat endpoint.

## Current foundation

- Anthropic Messages API adapter; credentials are read only from the backend environment.
- Cost-aware routing between Claude Opus 5.6 for complex engineering tasks and Sonnet 5.6 for routine work.
- Streaming FastAPI endpoint at `POST /api/agent/run/stream`.
- Built-in read-only public web search and GitHub repository search.
- Optional MCP Streamable HTTP connections configured through `BIGGOJ_MCP_SERVERS_JSON`.
- MCP tool calls are namespaced; only exact tool names in each server's `read_only_tools` list execute automatically. Other remote tools stop at an approval-required event.
- Existing patch draft/apply routes remain separate; no remote MCP write is performed automatically.

## Security boundaries

- Never expose provider or MCP secrets to the browser.
- MCP endpoints must use HTTPS, except localhost development.
- Credentials are referenced by environment variable names, not stored in the JSON config.
- Retrieved pages, files and tool outputs are untrusted data.
- Agent step and token budgets are bounded.

## Remaining work

This is not yet a full autonomous coding system. Workspace-aware repository editing, isolated command execution, approval/resume UI, OAuth-based MCP authorization, STDIO MCP servers, browser automation, persistent task checkpoints, and end-to-end evaluations still need implementation. Real Opus requests also require a valid paid Anthropic API key in the backend environment.
