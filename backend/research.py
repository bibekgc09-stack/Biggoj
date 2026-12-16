from __future__ import annotations
import asyncio, html as html_module, re, httpx
from urllib.parse import parse_qs, unquote, urlparse
STOP={"the","and","for","with","from","make","build","create","please","this","that","into","using","about","को","और","का","की","के","एक","बनाओ","करो","मुझे"}
def keywords(prompt: str) -> str:
    words=re.findall(r"[A-Za-z0-9+#.-]{3,}",prompt.lower())
    chosen=[w for w in words if w not in STOP][:6]
    return " ".join(chosen) or "python"
async def github_research(prompt: str) -> list[dict]:
    headers={"Accept":"application/vnd.github+json","User-Agent":"Biggoj-Agent/0.1"}
    async with httpx.AsyncClient(timeout=8,headers=headers) as client:
        response=await client.get("https://api.github.com/search/repositories",params={"q":keywords(prompt)+" in:name,description","sort":"stars","per_page":5})
        if response.status_code==403: return []
        response.raise_for_status(); payload=response.json()
    return [{"title":x.get("full_name","Unknown"),"url":x.get("html_url",""),"description":(x.get("description") or "")[:220],"stars":x.get("stargazers_count",0),"license":(x.get("license") or {}).get("spdx_id")} for x in payload.get("items",[])[:5]]

def _clean_url(url: str) -> str:
    url = html_module.unescape(url.strip())
    if "uddg=" in url:
        values = parse_qs(urlparse(url).query).get("uddg")
        if values:
            return unquote(values[0])
    if url.startswith("//"):
        url = "https:" + url
    return url

async def web_search(prompt: str, limit: int = 5) -> list[dict]:
    headers = {"User-Agent": "Biggoj-Agent/0.1"}
    async with httpx.AsyncClient(timeout=8, headers=headers, follow_redirects=True) as client:
        response = await client.get("https://lite.duckduckgo.com/lite/", params={"q": keywords(prompt)})
        if response.status_code != 200:
            return []
        html = response.text
    links = re.findall(r"href=\"([^\"]+)\"[^>]*class='result-link'[^>]*>([^<]+)</a>", html)
    return [{"title": html_module.unescape(re.sub(r"<[^>]+>", "", title)).strip(), "url": _clean_url(url)} for url, title in links[:limit]]

def auto_questions(prompt: str) -> list[str]:
    base = keywords(prompt)
    return [base, f"{base} guide", f"{base} example"]

async def auto_web_research(prompt: str, limit: int = 5) -> list[dict]:
    batches = await asyncio.gather(
        *(web_search(question, limit=3) for question in auto_questions(prompt)),
        return_exceptions=True,
    )
    seen: set[str] = set()
    results: list[dict] = []
    for batch in batches:
        if isinstance(batch, Exception):
            continue
        for item in batch:
            if item["url"] not in seen:
                seen.add(item["url"])
                results.append(item)
    return results[:limit]
