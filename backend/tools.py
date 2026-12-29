"""Read-only research tools exposed to the model agent."""
from __future__ import annotations
import asyncio
from html.parser import HTMLParser
from urllib.parse import quote_plus
import httpx
from backend.research import github_research

class _DDGParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.results = []
        self._current = None
        self._capture = None
        self._text = []

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "a" and "result__a" in attrs.get("class", ""):
            self._current = {"title": "", "url": attrs.get("href", "")}
            self._capture = "title"
        elif tag in ("a", "div") and "result__snippet" in attrs.get("class", ""):
            if self._current is not None:
                self._capture = "snippet"

    def handle_data(self, data):
        if self._capture and self._current is not None:
            self._current[self._capture] += data

    def handle_endtag(self, tag):
        if tag == "a" and self._capture == "title" and self._current:
            self._capture = None
            self.results.append(self._current)
            self._current = None
        elif tag == "a" and self._capture == "snippet":
            self._capture = None

async def web_search(args: dict) -> dict:
    query = str(args.get("query", "")).strip()[:400]
    if not query:
        return {"error": "A search query is required."}
    try:
        async with httpx.AsyncClient(timeout=15, follow_redirects=True,
                                     headers={"User-Agent": "BiggojResearch/0.1"}) as client:
            response = await client.get("https://html.duckduckgo.com/html/?q=" + quote_plus(query))
            response.raise_for_status()
        parser = _DDGParser()
        parser.feed(response.text)
        return {"query": query, "results": parser.results[:6]}
    except Exception as exc:
        return {"error": f"Web search failed: {type(exc).__name__}: {exc}"}

async def github_search(args: dict) -> dict:
    query = str(args.get("query", "")).strip()[:400]
    if not query:
        return {"error": "A repository search query is required."}
    try:
        results = await asyncio.wait_for(github_research(query), timeout=15)
        return {"query": query, "results": results}
    except Exception as exc:
        return {"error": f"GitHub search failed: {type(exc).__name__}: {exc}"}
