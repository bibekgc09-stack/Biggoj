"""Small, provider-isolated Anthropic Messages API client."""
from __future__ import annotations
import os
from typing import Any
import httpx

class ProviderError(RuntimeError):
    pass

class AnthropicProvider:
    def __init__(self, api_key: str | None = None, base_url: str | None = None, timeout: float = 90.0) -> None:
        self.api_key = api_key or os.getenv("ANTHROPIC_API_KEY", "")
        self.base_url = (base_url or os.getenv("ANTHROPIC_BASE_URL", "https://api.anthropic.com")).rstrip("/")
        self.timeout = timeout
        if not self.api_key:
            raise ProviderError("ANTHROPIC_API_KEY is not configured on the server")

    async def create_message(self, *, model: str, messages: list[dict[str, Any]], system: str,
                             tools: list[dict[str, Any]] | None = None, max_tokens: int = 4096) -> dict[str, Any]:
        payload: dict[str, Any] = {"model": model, "max_tokens": max_tokens, "system": system, "messages": messages}
        if tools:
            payload["tools"] = tools
        headers = {"x-api-key": self.api_key, "anthropic-version": "2023-06-01", "content-type": "application/json"}
        try:
            async with httpx.AsyncClient(timeout=self.timeout) as client:
                response = await client.post(f"{self.base_url}/v1/messages", headers=headers, json=payload)
            response.raise_for_status()
            data = response.json()
        except httpx.HTTPStatusError as exc:
            raise ProviderError(f"Anthropic API returned HTTP {exc.response.status_code}: {exc.response.text[:1000]}") from exc
        except (httpx.HTTPError, ValueError) as exc:
            raise ProviderError(f"Anthropic request failed: {exc}") from exc
        if not isinstance(data, dict) or not isinstance(data.get("content"), list):
            raise ProviderError("Anthropic returned an unexpected response shape")
        return data
