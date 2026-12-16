from __future__ import annotations

import os
from typing import Any

import httpx

DEFAULT_OLLAMA_URL = "http://127.0.0.1:11434"
DEFAULT_MODEL = "qwen2.5-coder:1.5b"


def model_settings() -> dict[str, str]:
    """Read local model settings without exposing secrets to the browser."""
    return {
        "provider": "ollama",
        "base_url": os.getenv("BIGGOJ_OLLAMA_URL", DEFAULT_OLLAMA_URL).rstrip("/"),
        "model": os.getenv("BIGGOJ_MODEL", DEFAULT_MODEL),
    }


def public_model_status() -> dict[str, Any]:
    settings = model_settings()
    return {
        "provider": settings["provider"],
        "model": settings["model"],
        "configured": True,
        "local_only": settings["base_url"].startswith(
            ("http://127.0.0.1", "http://localhost", "http://[::1]")
        ),
        "setup": "Install Ollama and pull the configured model to enable AI responses.",
    }


async def generate_response(prompt: str, context: str = "") -> str | None:
    """Generate an answer through a local Ollama server; return None if unavailable."""
    settings = model_settings()
    system = (
        "You are Biggoj, a careful software engineering and web research assistant. "
        "Answer in the user's language. For coding tasks, provide complete, runnable "
        "examples and explain file paths. Be honest about what you did not execute or "
        "verify. Never claim that repository files were changed: this endpoint only "
        "generates text. Prefer lightweight solutions suitable for Android devices "
        "with 4 GB RAM. Do not invent research sources."
    )
    user_message = prompt
    if context:
        user_message += "\n\nVerified context from Biggoj tools:\n" + context

    timeout = httpx.Timeout(27.0, connect=2.5)
    async with httpx.AsyncClient(timeout=timeout) as client:
        response = await client.post(
            settings["base_url"] + "/api/chat",
            json={
                "model": settings["model"],
                "messages": [
                    {"role": "system", "content": system},
                    {"role": "user", "content": user_message},
                ],
                "stream": False,
                "options": {"temperature": 0.2, "num_ctx": 4096},
            },
        )
        response.raise_for_status()
        payload = response.json()
    message = payload.get("message", {})
    content = message.get("content", "") if isinstance(message, dict) else ""
    return content.strip() or None
