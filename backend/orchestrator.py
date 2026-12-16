from __future__ import annotations

import asyncio
import re
import time
from typing import AsyncIterator
from urllib.parse import urlparse

import httpx

from backend.llm import generate_response, public_model_status
from backend.research import github_research, web_search
from backend.web_browser import read_webpage

MAX_ITERATIONS = 5
TIMEOUT_SECONDS = 55


class AgentOrchestrator:
    """Chat-first assistant: answer ordinary conversation immediately; browse on intent."""

    async def run(self, prompt: str) -> AsyncIterator[dict]:
        started = time.monotonic()
        clean = prompt.strip()
        greeting = self._greeting_reply(clean)
        if greeting:
            yield {"type": "result", "data": {
                "answer": greeting, "research": [], "mode": "instant-chat",
                "suggestions": [], "iterations": 0,
            }}
            return

        yield {"type": "step", "title": "सवाल समझ रहा हूँ", "detail": "पहले तय कर रहा हूँ कि वेब की जरूरत है या नहीं"}
        research = []
        urls = self._extract_urls(clean)
        should_browse = bool(urls) or self._needs_research(clean)

        if should_browse:
            if urls:
                yield {"type": "step", "title": "आपका लिंक खोल रहा हूँ", "detail": "दिए गए सार्वजनिक वेब पेज को पढ़ रहा हूँ"}
                targets = [{"title": urlparse(url).netloc or url, "url": url, "description": "आपका दिया हुआ लिंक", "source": urlparse(url).netloc} for url in urls[:3]]
            else:
                yield {"type": "step", "title": "इंटरनेट पर खोज रहा हूँ", "detail": "आपके सवाल से जुड़े सार्वजनिक स्रोत ढूँढ रहा हूँ"}
                try:
                    research = await asyncio.wait_for(web_search(clean, limit=5), timeout=14)
                except (asyncio.TimeoutError, httpx.HTTPError, ValueError):
                    research = []
                if not research and self._needs_github(clean):
                    try:
                        research = await asyncio.wait_for(github_research(clean), timeout=8)
                    except Exception:
                        research = []
                targets = research[:3]

            if targets:
                yield {"type": "step", "title": "ब्राउज़र से पेज पढ़ रहा हूँ", "detail": f"{len(targets)} सार्वजनिक पेज"}
                async def read_one(item):
                    try:
                        page = await asyncio.wait_for(read_webpage(item["url"]), timeout=18)
                        item["page_text"] = page["text"]
                        item["reader"] = page["reader"]
                        item["title"] = page.get("title") or item["title"]
                    except Exception as exc:
                        item["page_error"] = str(exc)[:180]
                await asyncio.gather(*(read_one(item) for item in targets))
                if urls:
                    research = targets
                yield {"type": "step", "title": "वेबसाइट पढ़ना पूरा", "detail": f"{sum(bool(x.get('page_text')) for x in targets)} पेज पढ़े"}
            elif not urls:
                yield {"type": "step", "title": "सर्च परिणाम नहीं मिले", "detail": "अब उपलब्ध जानकारी के आधार पर जवाब तैयार कर रहा हूँ"}

        research_context = "\n\n".join(
            f"Title: {item.get('title', '')}\nURL: {item.get('url', '')}\n"
            f"Search snippet: {item.get('description', '')}\n"
            f"Page text: {item.get('page_text', 'Page could not be read')[:7000]}"
            for item in research[:5]
        )
        answer = None
        mode = "rule-based-fallback"
        yield {"type": "step", "title": "जवाब तैयार कर रहा हूँ",
               "detail": f"स्थानीय AI मॉडल · {public_model_status()['model']}"}
        try:
            answer = await asyncio.wait_for(generate_response(clean, research_context), timeout=30)
            if answer:
                mode = "ollama"
        except (asyncio.TimeoutError, httpx.HTTPError, ValueError, OSError):
            answer = None

        if not answer:
            answer = self._fallback(clean, research)
        yield {"type": "result", "data": {
            "answer": answer, "research": [
                {k: v for k, v in item.items() if k != "page_text"} for item in research
            ], "mode": mode, "suggestions": [], "iterations": 1,
        }}

    def _greeting_reply(self, prompt: str) -> str | None:
        text = re.sub(r"[.!?,\\s]+", " ", prompt.casefold()).strip()
        greetings = {
            "hi": "हेलो! 😊 कैसे हो? बताओ, आज क्या करना है?",
            "hii": "हेलो! 😊 बोलो, मैं सुन रहा हूँ।",
            "hello": "हेलो! 😊 कैसे मदद करूँ?",
            "hey": "हेय! 😊 क्या चल रहा है?",
            "नमस्ते": "नमस्ते! 🙏 बताइए, मैं आपकी क्या मदद करूँ?",
            "नमस्कार": "नमस्कार! 🙏 कैसे मदद करूँ?",
            "हेलो": "हेलो! 😊 बताओ, क्या करना है?",
            "हाय": "हाय! 😊 बोलो, क्या मदद चाहिए?",
            "धन्यवाद": "खुशी हुई मदद करके! 😊 और कुछ चाहिए?",
            "शुक्रिया": "आपका स्वागत है! 😊",
            "thanks": "You're welcome! 😊",
            "thank you": "You're welcome! 😊",
            "good morning": "Good morning! ☀️ आपका दिन अच्छा रहे।",
            "good night": "Good night! 🌙 आराम से सोइए।",
        }
        return greetings.get(text)

    def _extract_urls(self, prompt: str) -> list[str]:
        found = re.findall(r"https?://[^\\s<>\"']+", prompt)
        return list(dict.fromkeys(url.rstrip(".,);]") for url in found))

    def _needs_research(self, prompt: str) -> bool:
        # Browse only when the user asks for fresh/current information or explicitly requests research.
        return bool(re.search(
            r"\\b(search|google|browse|web|internet|look up|find sources|research|latest|today|current|"
            r"news|price|weather|stock|exchange rate|live|recent|update)\\b|"
            r"सर्च|खोजो|ढूँढो|इंटरनेट पर|वेब पर|ताज़ा|आज की खबर|लेटेस्ट|अभी का भाव|मौसम बताओ|"
            r"रिसर्च करो|स्रोत ढूँढो|कीमत पता करो", prompt, re.I))

    def _needs_github(self, prompt: str) -> bool:
        return bool(re.search(r"github|repository|repo|open.?source|library|framework|code", prompt, re.I))

    def _fallback(self, prompt: str, research: list[dict]) -> str:
        if research:
            lines = ["वेब से ये स्रोत मिले हैं। लेकिन स्थानीय AI मॉडल उपलब्ध नहीं है, इसलिए मैं अभी इनका पूरा सार नहीं बना पा रहा हूँ।", ""]
            lines.extend(f"{i}. {x.get('title', 'Source')}\n   {x.get('url', '')}"
                         for i, x in enumerate(research, 1))
            lines.append("\nबेहतर विश्लेषण के लिए Ollama और configured model चालू करें।")
            return "\n".join(lines)
        return ("अभी स्थानीय AI मॉडल उपलब्ध नहीं है। Ollama चालू करके दोबारा कोशिश करें। "
                "सामान्य अभिवादन का जवाब Biggoj बिना सर्च के तुरंत दे सकता है।")
