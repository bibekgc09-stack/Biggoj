# MCP integration boundary

Biggoj keeps MCP tools behind a separate adapter boundary. The first web prototype does not start arbitrary MCP servers or execute tools automatically.

Recommended next implementation:
- Use the official Python MCP SDK (mcp) with stdio or Streamable HTTP transports.
- Maintain an allowlist of server names and tool names.
- Validate JSON input against each discovered tool schema.
- Require user approval for write/destructive actions (GitHub commits, cloud changes, file deletion).
- Apply per-tool timeouts and log tool name, arguments summary, and outcome.
- Never expose API keys in browser JavaScript; keep secrets in environment variables.

No MCP server is configured by default. This is intentional and keeps the starter safe.
