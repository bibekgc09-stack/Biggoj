from __future__ import annotations

from html.parser import HTMLParser
from urllib.parse import parse_qs, quote_plus, urlparse
import re

import httpx


class _DuckDuckGoParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.items: list[dict] = []
        self._current: dict | None = None
        self._capture = ""

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        classes = attrs.get("class", "")
        if tag == "a" and "result__a" in classes:
            self._current = {"title": "", "url": attrs.get("href", "")}
            self._capture = "title"
        elif tag in ("a", "div", "td") and "result__snippet" in classes:
            if self._current is not None:
                self._capture = "snippet"

    def handle_data(self, data):
        if self._current is not None and self._capture:
            self._current[self._capture] = (
                self._current.get(self._capture, "") + data
            )

    def handle_endtag(self, tag):
        if tag == "a" and self._current and self._capture == "title":
            self._capture = ""
        elif tag in ("a", "div", "td") and self._current and self._capture == "snippet":
            self._capture = ""

    def handle_startendtag(self, tag, attrs):
        self.handle_starttag(tag, attrs)
        self.handle_endtag(tag)


def _clean_url(raw: str) -> str:
    parsed = urlparse(raw)
    if "duckduckgo.com" in parsed.netloc:
        target = parse_qs(parsed.query).get("uddg", [""])[0]
        if target:
            return target
    return raw


async def web_search(query: str, limit: int = 5) -> list[dict]:
    """Search public web pages via DuckDuckGo HTML; no API key required."""
    query = re.sub(r"\s+", " ", query).strip()[:400]
    if not query:
        return []
    headers = {
        "User-Agent": "Mozilla/5.0 (compatible; BiggojResearch/1.0)",
        "Accept": "text/html",
    }
    async with httpx.AsyncClient(timeout=10, follow_redirects=True, headers=headers) as client:
        response = await client.get(
            "https://html.duckduckgo.com/html/",
            params={"q": query},
        )
        response.raise_for_status()
    parser = _DuckDuckGoParser()
    parser.feed(response.text)
    results = []
    for item in parser.items:
        url = _clean_url(item.get("url", ""))
        title = re.sub(r"\s+", " ", item.get("title", "")).strip()
        snippet = re.sub(r"\s+", " ", item.get("snippet", "")).strip()
        if title and url.startswith(("https://", "http://")):
            results.append({
                "title": title[:180],
                "url": url,
                "description": snippet[:400],
                "source": urlparse(url).netloc,
            })
        if len(results) >= max(1, min(limit, 8)):
            break
    return results
