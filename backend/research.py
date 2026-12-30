from __future__ import annotations

import asyncio
import re
from html.parser import HTMLParser
from urllib.parse import parse_qs, urlparse

import httpx


class _ResultParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.items: list[dict] = []
        self.current: dict | None = None
        self.capture = ""
        self.in_bing_result = False

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        classes = a.get("class", "").split()
        if tag == "li" and "b_algo" in classes:
            self.in_bing_result = True
        if tag == "a" and ("result__a" in classes or "result-link" in classes or
                           (self.in_bing_result and self.capture == "")):
            if self.current and self.current.get("title"):
                self.items.append(self.current)
            self.current = {"title": "", "url": a.get("href", ""), "snippet": ""}
            self.capture = "title"
        elif self.current and ({"result__snippet", "result-snippet"} & set(classes)):
            self.capture = "snippet"
        elif self.current and self.in_bing_result and tag == "p":
            self.capture = "snippet"

    def handle_data(self, data):
        if self.current is not None and self.capture:
            self.current[self.capture] += data

    def handle_endtag(self, tag):
        if tag == "a" and self.capture == "title":
            self.capture = ""
        elif self.capture == "snippet" and tag in {"a", "p", "div", "td"}:
            self.capture = ""
        elif tag == "li" and self.in_bing_result:
            self.in_bing_result = False
            self.capture = ""

    def close(self):
        super().close()
        if self.current and self.current.get("title"):
            self.items.append(self.current)


def _clean_url(raw: str) -> str:
    parsed = urlparse(raw)
    if "duckduckgo.com" in parsed.netloc:
        return parse_qs(parsed.query).get("uddg", [raw])[0]
    return raw


async def _html_engine(client: httpx.AsyncClient, engine: str, query: str) -> list[dict]:
    if engine == "DuckDuckGo":
        response = await client.get("https://html.duckduckgo.com/html/", params={"q": query})
    else:
        response = await client.get("https://www.bing.com/search", params={"q": query})
    response.raise_for_status()
    parser = _ResultParser()
    parser.feed(response.text)
    parser.close()
    found = []
    for item in parser.items:
        url = _clean_url(item.get("url", ""))
        title = re.sub(r"\s+", " ", item.get("title", "")).strip()
        snippet = re.sub(r"\s+", " ", item.get("snippet", "")).strip()
        host = urlparse(url).netloc.lower()
        if title and url.startswith("https://") and host and not any(x in host for x in ("duckduckgo.com", "bing.com")):
            found.append({"title": title[:180], "url": url,
                          "description": snippet[:500], "source": host})
    return found


async def _wikipedia(client: httpx.AsyncClient, query: str) -> list[dict]:
    response = await client.get(
        "https://en.wikipedia.org/w/api.php",
        params={"action": "opensearch", "search": query, "limit": 3, "namespace": 0, "format": "json"},
    )
    response.raise_for_status()
    data = response.json()
    return [{"title": data[1][i], "url": data[3][i],
             "description": data[2][i], "source": "wikipedia.org"}
            for i in range(min(len(data[1]), len(data[3])))]


async def web_search(query: str, limit: int = 5) -> list[dict]:
    """Keyless multi-engine search; upstream engines may rate-limit requests."""
    query = re.sub(r"\s+", " ", query).strip()[:300]
    if not query:
        return []
    headers = {"User-Agent": "Mozilla/5.0 (compatible; BiggojResearch/1.0)", "Accept": "text/html"}
    async with httpx.AsyncClient(timeout=10, follow_redirects=True, headers=headers) as client:
        outcomes = await asyncio.gather(
            _html_engine(client, "DuckDuckGo", query),
            _html_engine(client, "Bing", query),
            _wikipedia(client, query),
            return_exceptions=True,
        )
    results: list[dict] = []
    seen: set[str] = set()
    for outcome in outcomes:
        if isinstance(outcome, Exception):
            continue
        for item in outcome:
            url = item.get("url", "")
            if url and url not in seen:
                seen.add(url)
                results.append(item)
            if len(results) >= max(1, min(limit, 10)):
                return results
    return results
