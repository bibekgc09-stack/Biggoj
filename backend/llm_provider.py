"""Provider-isolated Anthropic and Ollama/OpenAI-compatible clients."""
from __future__ import annotations
import json, os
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
        if tools: payload["tools"] = tools
        headers = {"x-api-key": self.api_key, "anthropic-version": "2023-06-01", "content-type": "application/json"}
        try:
            async with httpx.AsyncClient(timeout=self.timeout) as client:
                response = await client.post(f"{self.base_url}/v1/messages", headers=headers, json=payload)
            response.raise_for_status(); data = response.json()
        except httpx.HTTPStatusError as exc:
            raise ProviderError(f"Anthropic API returned HTTP {exc.response.status_code}: {exc.response.text[:1000]}") from exc
        except (httpx.HTTPError, ValueError) as exc:
            raise ProviderError(f"Anthropic request failed: {exc}") from exc
        if not isinstance(data, dict) or not isinstance(data.get("content"), list):
            raise ProviderError("Anthropic returned an unexpected response shape")
        return data

class OllamaProvider:
    """Ollama /v1/chat/completions adapter with Biggoj tool-call translation."""
    def __init__(self, base_url: str | None = None, api_key: str | None = None, timeout: float = 300.0) -> None:
        self.base_url = (base_url or os.getenv("OLLAMA_BASE_URL", "http://127.0.0.1:11434")).rstrip("/")
        self.api_key = api_key if api_key is not None else os.getenv("OLLAMA_API_KEY", "")
        self.timeout = timeout
        if not self.base_url.startswith(("http://", "https://")):
            raise ProviderError("OLLAMA_BASE_URL must be an http(s) URL")

    @staticmethod
    def to_openai_messages(messages: list[dict[str, Any]], system: str) -> list[dict[str, Any]]:
        result=[{"role":"system","content":system}]
        for message in messages:
            role=message.get("role","user"); content=message.get("content","")
            if isinstance(content,str):
                result.append({"role":role,"content":content}); continue
            if not isinstance(content,list):
                result.append({"role":role,"content":str(content)}); continue
            if role=="assistant":
                texts=[b.get("text","") for b in content if isinstance(b,dict) and b.get("type")=="text"]
                calls=[]
                for b in content:
                    if isinstance(b,dict) and b.get("type")=="tool_use":
                        calls.append({"id":b.get("id",""),"type":"function","function":{
                            "name":b.get("name",""),"arguments":json.dumps(b.get("input",{}),ensure_ascii=False)}})
                item={"role":"assistant","content":"\n".join(texts) or None}
                if calls: item["tool_calls"]=calls
                result.append(item)
            else:
                for b in content:
                    if isinstance(b,dict) and b.get("type")=="tool_result":
                        result.append({"role":"tool","tool_call_id":b.get("tool_use_id",""),"content":str(b.get("content",""))})
                    elif isinstance(b,dict) and b.get("type")=="text":
                        result.append({"role":"user","content":b.get("text","")})
        return result

    @staticmethod
    def from_openai_response(data: dict[str, Any]) -> dict[str, Any]:
        try: message=data["choices"][0]["message"]
        except (KeyError,IndexError,TypeError) as exc:
            raise ProviderError("Ollama returned an unexpected chat-completions response") from exc
        blocks=[]
        if message.get("content"): blocks.append({"type":"text","text":str(message["content"])})
        for call in message.get("tool_calls",[]) or []:
            fn=call.get("function",{}); raw=fn.get("arguments",{})
            if isinstance(raw,str):
                try: raw=json.loads(raw) if raw else {}
                except json.JSONDecodeError: raw={}
            blocks.append({"type":"tool_use","id":call.get("id",""),"name":fn.get("name",""),
                           "input":raw if isinstance(raw,dict) else {}})
        finish=data.get("choices",[{}])[0].get("finish_reason")
        return {"content":blocks,"stop_reason":"tool_use" if any(b["type"]=="tool_use" for b in blocks)
                else ("end_turn" if finish=="stop" else finish or "end_turn")}

    async def create_message(self, *, model: str, messages: list[dict[str, Any]], system: str,
                             tools: list[dict[str, Any]] | None = None, max_tokens: int = 4096) -> dict[str, Any]:
        payload={"model":model,"messages":self.to_openai_messages(messages,system),
                 "stream":False,"options":{"num_predict":max_tokens}}
        if tools:
            payload["tools"]=[{"type":"function","function":{"name":t["name"],"description":t.get("description",""),
                "parameters":t.get("input_schema",{"type":"object","properties":{}})}} for t in tools]
        endpoint=self.base_url+("/chat/completions" if self.base_url.endswith("/v1") else "/v1/chat/completions")
        headers={"content-type":"application/json"}
        if self.api_key: headers["authorization"]=f"Bearer {self.api_key}"
        try:
            async with httpx.AsyncClient(timeout=self.timeout) as client:
                response=await client.post(endpoint,headers=headers,json=payload)
            response.raise_for_status(); data=response.json()
        except httpx.HTTPStatusError as exc:
            raise ProviderError(f"Ollama returned HTTP {exc.response.status_code}: {exc.response.text[:1000]}") from exc
        except (httpx.HTTPError,ValueError) as exc:
            raise ProviderError(f"Ollama request failed: {exc}") from exc
        if not isinstance(data,dict): raise ProviderError("Ollama returned an invalid response")
        return self.from_openai_response(data)

def provider_from_env():
    provider=os.getenv("BIGGOJ_PROVIDER","anthropic").strip().lower()
    if provider=="ollama": return OllamaProvider()
    if provider=="anthropic": return AnthropicProvider()
    raise ProviderError(f"Unsupported BIGGOJ_PROVIDER: {provider}")
