# Connect MCP servers to Biggoj

Biggoj can connect to up to eight MCP servers that expose the **Streamable HTTP** transport. Connections are opened for each agent run and closed when that run ends.

## Environment configuration

Set `BIGGOJ_MCP_SERVERS_JSON` on the backend as a JSON array. Do not put API keys or bearer tokens directly in this JSON or in server URLs.

Example:

```json
[
  {
    "id": "docs",
    "url": "https://mcp.example.com/mcp",
    "headers_env": {
      "Authorization": "DOCS_MCP_TOKEN"
    },
    "read_only_tools": ["search_docs", "list_pages", "get_page"]
  }
]
```

Then set the backend environment variable `DOCS_MCP_TOKEN` to the secret value. `headers_env` maps HTTP header names to environment variable names.

- Server IDs may contain letters, numbers, underscores and hyphens.
- HTTPS is required; plain HTTP is accepted only for localhost development.
- `read_only_tools` is an explicit allowlist of remote tool names that Biggoj may execute without an approval gate. Other discovered tools are visible to the model but stop at the existing approval-required event; they are not executed.
- Remote tools are namespaced as `mcp_<server-id>_<tool-name>`.
- Biggoj currently supports Streamable HTTP only. STDIO launch, OAuth handshakes, and approval/resume UI are not implemented yet.

The backend must be restarted after changing environment variables. Check `GET /api/health` for `mcp_configured`. A true value confirms configuration is present, not that a remote server has authenticated successfully; the first agent run verifies the connection.
