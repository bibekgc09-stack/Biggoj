from __future__ import annotations

import asyncio
import ipaddress
import socket
from html.parser import HTMLParser
from urllib.parse import urlparse

import httpx


class _TextExtractor(HTMLParser):
    SKIP = {"script", "style", "noscript", "svg", "nav", "footer", "header"}
    def __init__(self):
        super().__init__()
        self.parts: list[str] = []
        self.skip = 0

    def handle_starttag(self, tag, attrs):
        if tag.lower() in self.SKIP:
            self.skip += 1
        elif tag.lower() in {"p", "div", "li", "h1", "h2", "h3", "br"} and not self.skip:
            self.parts.append("\n")

    def handle_endtag(self, tag):
        if tag.lower() in self.SKIP and self.skip:
            self.skip -= 1
        elif tag.lower() in {"p", "div", "li", "h1", "h2", "h3"} and not self.skip:
            self.parts.append("\n")

    def handle_data(self, data):
        if not self.skip:
            text = " ".join(data.split())
            if text:
                self.parts.append(text)


async def _assert_public_url(url: str) -> None:
    parsed = urlparse(url)
    if parsed.scheme not in {"http", "https"} or not parsed.hostname:
        raise ValueError("Only public http/https web pages are allowed.")
    if parsed.username or parsed.password:
        raise ValueError("URLs containing credentials are not allowed.")
    host = parsed.hostname.lower()
    if host in {"localhost", "localhost.localdomain"} or host.endswith(".local"):
        raise ValueError("Private/local network addresses are blocked.")
    try:
        ip = ipaddress.ip_address(host)
        if not ip.is_global:
            raise ValueError("Private or reserved network addresses are blocked.")
    except ValueError as exc:
        if "blocked" in str(exc):
            raise
        try:
            records = await asyncio.to_thread(socket.getaddrinfo, host, None, type=socket.SOCK_STREAM)
        except OSError as dns_error:
            raise ValueError("Could not resolve the public website.") from dns_error
        for record in records:
            if not ipaddress.ip_address(record[4][0]).is_global:
                raise ValueError("Website resolves to a private or reserved address.")


async def read_webpage(url: str, max_chars: int = 12000) -> dict:
    """Read a public page. Prefer a real Chromium page; fall back to plain HTTP."""
    await _assert_public_url(url)
    try:
        from playwright.async_api import async_playwright
    except ImportError:
        async with httpx.AsyncClient(
            timeout=15, follow_redirects=True,
            headers={"User-Agent": "Mozilla/5.0 (compatible; BiggojBrowser/1.0)"},
        ) as client:
            response = await client.get(url)
            await _assert_public_url(str(response.url))
            response.raise_for_status()
            content_type = response.headers.get("content-type", "")
            if "text/html" not in content_type and "text/plain" not in content_type:
                raise ValueError("This page is not HTML/text.")
            parser = _TextExtractor()
            parser.feed(response.text)
            text = " ".join(" ".join(parser.parts).split())
            return {"title": response.url.host if hasattr(response.url, "host") else str(response.url),
                    "url": str(response.url), "text": text[:max_chars], "reader": "http"}

    async with async_playwright() as playwright:
        browser = await playwright.chromium.launch(headless=True)
        try:
            context = await browser.new_context(
                java_script_enabled=True,
                service_workers="block",
                ignore_https_errors=False,
            )
            page = await context.new_page()
            async def guard(route):
                try:
                    await _assert_public_url(route.request.url)
                    await route.continue_()
                except ValueError:
                    await route.abort()
            await page.route("**/*", guard)
            response = await page.goto(url, wait_until="domcontentloaded", timeout=18000)
            final_url = page.url
            await _assert_public_url(final_url)
            if response and response.status >= 400:
                raise ValueError(f"Website returned HTTP {response.status}.")
            title = await page.title()
            body = await page.locator("body").inner_text(timeout=8000)
            return {"title": title[:300], "url": final_url,
                    "text": " ".join(body.split())[:max_chars], "reader": "playwright"}
        finally:
            await browser.close()
