from __future__ import annotations

import asyncio
import json
import os
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
CONFIG_PATH = Path(os.getenv("BIGGOJ_MCP_CONFIG", ROOT / "mcp_servers.json"))


class MCPError(RuntimeError):
    pass


class StdioMCPServer:
    """Small MCP stdio client using newline-delimited JSON-RPC 2.0."""

    def __init__(self, name: str, command: list[str], env: dict[str, str] | None = None):
        self.name = name
        self.command = command
        self.env = env or {}
        self.process: asyncio.subprocess.Process | None = None
        self._next_id = 0
        self._lock = asyncio.Lock()
        self.tools: list[dict[str, Any]] = []

    async def start(self) -> None:
        if self.process and self.process.returncode is None:
            return
        if not self.command or not all(isinstance(x, str) for x in self.command):
            raise MCPError("MCP command must be a non-empty string array.")
        child_env = os.environ.copy()
        child_env.update(self.env)
        self.process = await asyncio.create_subprocess_exec(
            *self.command,
            stdin=asyncio.subprocess.PIPE,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.DEVNULL,
            env=child_env,
        )
        init = await self._request("initialize", {
            "protocolVersion": "2025-03-26",
            "capabilities": {},
            "clientInfo": {"name": "Biggoj", "version": "0.1.0"},
        })
        if not isinstance(init, dict):
            raise MCPError(f"{self.name}: invalid initialize response")
        await self._notify("notifications/initialized", {})
        listed = await self._request("tools/list", {})
        self.tools = listed.get("tools", []) if isinstance(listed, dict) else []

    async def _read_message(self) -> dict[str, Any]:
        if not self.process or not self.process.stdout:
            raise MCPError("MCP server is not running.")
        line = await asyncio.wait_for(self.process.stdout.readline(), timeout=35)
        if not line:
            raise MCPError(f"{self.name}: server closed its output.")
        try:
            payload = json.loads(line.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise MCPError(f"{self.name}: invalid JSON-RPC line.") from exc
        if not isinstance(payload, dict):
            raise MCPError(f"{self.name}: invalid JSON-RPC message.")
        return payload

    async def _request(self, method: str, params: dict[str, Any]) -> Any:
        async with self._lock:
            if not self.process or not self.process.stdin:
                raise MCPError(f"{self.name}: server is not running.")
            self._next_id += 1
            request_id = self._next_id
            message = {"jsonrpc": "2.0", "id": request_id, "method": method, "params": params}
            self.process.stdin.write((json.dumps(message, ensure_ascii=False) + "\n").encode())
            await self.process.stdin.drain()
            while True:
                response = await self._read_message()
                if response.get("id") != request_id:
                    continue
                if "error" in response:
                    raise MCPError(str(response["error"]))
                return response.get("result")

    async def _notify(self, method: str, params: dict[str, Any]) -> None:
        if not self.process or not self.process.stdin:
            raise MCPError(f"{self.name}: server is not running.")
        self.process.stdin.write((json.dumps({
            "jsonrpc": "2.0", "method": method, "params": params
        }, ensure_ascii=False) + "\n").encode())
        await self.process.stdin.drain()

    async def call_tool(self, name: str, arguments: dict[str, Any]) -> Any:
        await self.start()
        known = {item.get("name") for item in self.tools}
        if name not in known:
            raise MCPError(f"{self.name}: unknown tool {name}")
        return await self._request("tools/call", {"name": name, "arguments": arguments})

    async def close(self) -> None:
        if self.process and self.process.returncode is None:
            self.process.terminate()
            try:
                await asyncio.wait_for(self.process.wait(), timeout=3)
            except asyncio.TimeoutError:
                self.process.kill()
                await self.process.wait()


class MCPManager:
    def __init__(self):
        self.servers: dict[str, StdioMCPServer] = {}

    def _load_config(self) -> dict[str, Any]:
        if not CONFIG_PATH.exists():
            return {"mcpServers": {}}
        data = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
        if not isinstance(data, dict) or not isinstance(data.get("mcpServers", {}), dict):
            raise MCPError("mcp_servers.json must contain an mcpServers object.")
        return data

    async def discover(self) -> list[dict[str, Any]]:
        config = self._load_config()
        found = []
        for name, spec in config.get("mcpServers", {}).items():
            if not isinstance(spec, dict) or not isinstance(spec.get("command"), list):
                found.append({"server": name, "status": "invalid_config", "tools": []})
                continue
            server = self.servers.get(name)
            if server is None:
                server = StdioMCPServer(name, spec["command"], spec.get("env", {}))
                self.servers[name] = server
            try:
                await server.start()
                found.append({"server": name, "status": "connected", "tools": [
                    {"name": tool.get("name"), "description": tool.get("description", ""),
                     "inputSchema": tool.get("inputSchema", {})}
                    for tool in server.tools
                ]})
            except Exception as exc:
                found.append({"server": name, "status": "error", "error": str(exc)[:240], "tools": []})
        return found

    async def call(self, server_name: str, tool_name: str, arguments: dict[str, Any]) -> Any:
        await self.discover()
        server = self.servers.get(server_name)
        if not server:
            raise MCPError(f"Unknown MCP server: {server_name}")
        return await server.call_tool(tool_name, arguments)

    async def close(self) -> None:
        await asyncio.gather(*(server.close() for server in self.servers.values()),
                             return_exceptions=True)


mcp_manager = MCPManager()
