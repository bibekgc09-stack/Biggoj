"""Connect Biggoj to explicitly configured MCP Streamable HTTP servers."""
from __future__ import annotations

import json
import os
import re
from contextlib import AsyncExitStack
from typing import Any
from urllib.parse import urlparse

from backend.agent_runtime import AgentTool


class MCPConfigError(ValueError):
    pass


def load_mcp_config(raw: str | None = None) -> list[dict[str, Any]]:
    """Load server endpoints from BIGGOJ_MCP_SERVERS_JSON; secrets stay in env vars."""
    raw = os.getenv("BIGGOJ_MCP_SERVERS_JSON", "") if raw is None else raw
    if not raw.strip():
        return []
    try:
        servers = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise MCPConfigError(f"BIGGOJ_MCP_SERVERS_JSON is invalid JSON: {exc.msg}") from exc
    if not isinstance(servers, list) or len(servers) > 8:
        raise MCPConfigError("MCP config must be a JSON array with at most 8 servers.")

    seen: set[str] = set()
    clean: list[dict[str, Any]] = []
    for item in servers:
        if not isinstance(item, dict):
            raise MCPConfigError("Each MCP server entry must be an object.")
        server_id = item.get("id")
        url = item.get("url")
        if not isinstance(server_id, str) or not re.fullmatch(r"[a-zA-Z0-9_-]{1,32}", server_id):
            raise MCPConfigError("Each MCP server needs an id using 1-32 letters, numbers, '_' or '-'.")
        if server_id in seen:
            raise MCPConfigError(f"Duplicate MCP server id: {server_id}")
        seen.add(server_id)
        if not isinstance(url, str):
            raise MCPConfigError(f"MCP server '{server_id}' needs a URL.")
        parsed = urlparse(url)
        local_http = parsed.scheme == "http" and parsed.hostname in {"localhost", "127.0.0.1", "::1"}
        if parsed.scheme != "https" and not local_http:
            raise MCPConfigError(f"MCP server '{server_id}' must use HTTPS (HTTP is allowed only for localhost).")
        if not parsed.netloc or parsed.username or parsed.password:
            raise MCPConfigError(f"MCP server '{server_id}' has an invalid URL; do not put credentials in URLs.")

        headers_env = item.get("headers_env", {})
        if not isinstance(headers_env, dict) or any(
            not isinstance(k, str) or not isinstance(v, str) for k, v in headers_env.items()
        ):
            raise MCPConfigError(f"MCP server '{server_id}' headers_env must map header names to environment variable names.")
        read_only_tools = item.get("read_only_tools", [])
        if not isinstance(read_only_tools, list) or any(not isinstance(x, str) for x in read_only_tools):
            raise MCPConfigError(f"MCP server '{server_id}' read_only_tools must be a list of tool names.")
        clean.append({
            "id": server_id,
            "url": url,
            "headers_env": headers_env,
            "read_only_tools": set(read_only_tools),
        })
    return clean


def _tool_name(server_id: str, remote_name: str) -> str:
    safe = re.sub(r"[^a-zA-Z0-9_-]", "_", remote_name)[:64]
    return f"mcp_{server_id}_{safe}"


def _result_payload(result: Any) -> dict[str, Any]:
    if getattr(result, "isError", False):
        return {"error": "MCP tool reported an error.", "details": _content_text(result)}
    structured = getattr(result, "structuredContent", None)
    if structured is not None:
        return structured if isinstance(structured, dict) else {"result": structured}
    return {"text": _content_text(result)}


def _content_text(result: Any) -> str:
    parts = []
    for block in getattr(result, "content", []) or []:
        text = getattr(block, "text", None)
        if text:
            parts.append(str(text))
    return "\n".join(parts)[:20000]


class MCPToolBridge:
    """Owns MCP sessions for one agent run and exposes their tools to AgentRuntime."""

    def __init__(self, config: list[dict[str, Any]] | None = None) -> None:
        self.config = load_mcp_config() if config is None else config
        self._stack = AsyncExitStack()
        self._sessions: dict[str, Any] = {}
        self._tools: list[AgentTool] = []

    async def __aenter__(self) -> "MCPToolBridge":
        if not self.config:
            return self
        try:
            import httpx2
            from mcp import ClientSession
            from mcp.client.streamable_http import streamable_http_client
        except ImportError as exc:
            raise MCPConfigError("MCP support is not installed. Install requirements.txt again.") from exc

        try:
            for server in self.config:
                headers: dict[str, str] = {}
                for header, env_name in server["headers_env"].items():
                    value = os.getenv(env_name)
                    if value:
                        headers[header] = value
                http_client = httpx2.AsyncClient(
                    headers=headers,
                    timeout=httpx2.Timeout(30, read=120),
                )
                await self._stack.enter_async_context(http_client)
                read_stream, write_stream = await self._stack.enter_async_context(
                    streamable_http_client(server["url"], http_client=http_client)
                )
                session = await self._stack.enter_async_context(ClientSession(read_stream, write_stream))
                await session.initialize()
                self._sessions[server["id"]] = session
                listed = await session.list_tools()
                for remote_tool in listed.tools:
                    remote_name = remote_tool.name
                    schema = getattr(remote_tool, "inputSchema", None) or {
                        "type": "object", "properties": {}, "additionalProperties": True
                    }

                    async def invoke(arguments: dict[str, Any], *, _session=session, _name=remote_name):
                        result = await _session.call_tool(_name, arguments=arguments)
                        return _result_payload(result)

                    self._tools.append(AgentTool(
                        name=_tool_name(server["id"], remote_name),
                        description=f"MCP server {server['id']} tool {remote_name}: {remote_tool.description or 'No description supplied.'}",
                        input_schema=schema,
                        handler=invoke,
                        requires_approval=remote_name not in server["read_only_tools"],
                    ))
        except Exception:
            await self._stack.aclose()
            raise
        return self

    def agent_tools(self) -> list[AgentTool]:
        return list(self._tools)

    async def __aexit__(self, exc_type, exc, tb) -> None:
        await self._stack.aclose()
