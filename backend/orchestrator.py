from __future__ import annotations

import asyncio
import re
import time
from typing import AsyncIterator

import httpx

from backend.llm import generate_response, public_model_status
from backend.research import github_research, web_search
from backend.web_browser import read_webpage

MAX_ITERATIONS = 5
TIMEOUT_SECONDS = 55


class AgentOrchestrator:
    """Chat-first assistant with public web search, page reading and optional local LLM."""

    async def run(self, prompt: str) -> AsyncIterator[dict]:
        started = time.monotonic()
        yield {"type": "step", "title": "सवाल समझ रहा हूँ", "detail": "Biggoj Python assistant"}

        research = []
        if self._needs_research(prompt):
            yield {"type": "step", "title": "सर्च इंजन पर खोज रहा हूँ",
                   "detail": "DuckDuckGo public web search"}
            try:
                research = await asyncio.wait_for(web_search(prompt, limit=5), timeout=14)
            except (asyncio.TimeoutError, httpx.HTTPError, ValueError):
                research = []
            if not research and self._needs_github(prompt):
                try:
                    research = await asyncio.wait_for(github_research(prompt), timeout=8)
                except Exception:
                    research = []
            yield {"type": "step", "title": "सर्च परिणाम मिले",
                   "detail": f"{len(research)} लिंक मिले" if research else "सर्च सेवा ने अभी परिणाम नहीं दिए"}

            # Open and read a small number of public result pages, not just search snippets.
            if research:
                yield {"type": "step", "title": "वेब ब्राउज़र से वेबसाइटें पढ़ रहा हूँ",
                       "detail": "पहले 3 सार्वजनिक पेज खोले जा रहे हैं"}
                async def read_one(item):
                    try:
                        page = await asyncio.wait_for(read_webpage(item["url"]), timeout=22)
                        item["page_text"] = page["text"]
                        item["reader"] = page["reader"]
                        item["title"] = page.get("title") or item["title"]
                    except Exception as exc:
                        item["page_error"] = str(exc)[:180]
                await asyncio.gather(*(read_one(item) for item in research[:3]))
                yield {"type": "step", "title": "वेबसाइट पढ़ना पूरा",
                       "detail": f"{sum(bool(x.get('page_text')) for x in research[:3])} पेज का टेक्स्ट पढ़ा"}

        tasks = ["स्रोतों से तथ्य मिलाना", "जवाब तैयार करना", "स्रोतों की सीमा जाँचना"]
        for index, task in enumerate(tasks):
            if time.monotonic() - started > TIMEOUT_SECONDS:
                break
            yield {"type": "step", "title": f"विश्लेषण चरण {index + 1}/{len(tasks)}", "detail": task}

        research_context = "\n\n".join(
            f"Title: {item.get('title', '')}\nURL: {item.get('url', '')}\n"
            f"Search snippet: {item.get('description', '')}\n"
            f"Page text: {item.get('page_text', 'Page could not be read')[:9000]}"
            for item in research[:5]
        )
        answer = None
        mode = "rule-based-fallback"
        yield {"type": "step", "title": "AI जवाब तैयार कर रहा है",
               "detail": f"Optional local model · {public_model_status()['model']}"}
        try:
            answer = await asyncio.wait_for(generate_response(prompt, research_context), timeout=30)
            if answer:
                mode = "ollama"
        except (asyncio.TimeoutError, httpx.HTTPError, ValueError, OSError):
            answer = None

        if not answer:
            answer = self._fallback(prompt, research)

        yield {"type": "result", "data": {
            "answer": answer, "research": [
                {k: v for k, v in item.items() if k != "page_text"} for item in research
            ], "mode": mode, "suggestions": [], "iterations": len(tasks),
        }}

    def _needs_research(self, prompt: str) -> bool:
        if re.search(r"^(hi|hello|hey|नमस्ते|हेलो|धन्यवाद|thanks)\W*$", prompt.strip(), re.I):
            return False
        return bool(re.search(
            r"\?|क्या|कौन|कहाँ|कब|क्यों|कैसे|कितना|कितने|खोज|ढूँढ|वेब|इंटरनेट|"
            r"latest|today|current|news|research|compare|तुलना|जानकारी|बताओ|समझाओ|"
            r"price|कीमत|weather|मौसम|website|वेबसाइट|source|स्रोत", prompt, re.I))

    def _needs_github(self, prompt: str) -> bool:
        return bool(re.search(r"github|repository|repo|open.?source|library|framework|code", prompt, re.I))

    def _fallback(self, prompt: str, research: list[dict]) -> str:
        if research:
            lines = ["वेब से स्रोत मिले हैं, लेकिन स्थानीय AI मॉडल चालू नहीं है। मैं अभी इनका भरोसेमंद सार नहीं बना सकता।", ""]
            lines.extend(f"{i}. {x.get('title', 'Source')}\n   {x.get('url', '')}"
                         for i, x in enumerate(research, 1))
            lines.append("\nAI विश्लेषण के लिए Ollama और configured model चालू करें।")
            return "\n".join(lines)
        return ("अभी AI मॉडल उपलब्ध नहीं है और वेब खोज से स्रोत नहीं मिले। "
                "Ollama चालू करें या थोड़ी देर बाद दोबारा कोशिश करें।")
