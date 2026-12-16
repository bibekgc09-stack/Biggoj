from __future__ import annotations

import asyncio
import re
from typing import AsyncIterator
from urllib.parse import urlparse

import httpx

from backend.research import web_search
from backend.web_browser import read_webpage


class AgentOrchestrator:
    """Lightweight web-first assistant; no local LLM or model download required."""

    async def run(self, prompt: str) -> AsyncIterator[dict]:
        clean = prompt.strip()
        greeting = self._greeting_reply(clean)
        if greeting:
            yield {"type": "result", "data": {
                "answer": greeting, "research": [], "mode": "instant-chat",
                "suggestions": [], "iterations": 0,
            }}
            return

        urls = self._extract_urls(clean)
        research: list[dict] = []
        if urls:
            yield {"type": "step", "title": "आपका लिंक खोल रहा हूँ", "detail": "सार्वजनिक वेबसाइट पढ़ रहा हूँ"}
            targets = [{"title": urlparse(url).netloc, "url": url,
                        "description": "आपका दिया हुआ लिंक", "source": urlparse(url).netloc}
                       for url in urls[:3]]
        elif self._needs_research(clean):
            yield {"type": "step", "title": "सर्च इंजन से खोज रहा हूँ",
                   "detail": "DuckDuckGo, Bing और Wikipedia पर खोज रहा हूँ"}
            try:
                research = await asyncio.wait_for(web_search(clean, limit=7), timeout=18)
            except (asyncio.TimeoutError, httpx.HTTPError, ValueError):
                research = []
            targets = research[:4]
        else:
            targets = []

        if targets:
            yield {"type": "step", "title": "वेबसाइटें पढ़ रहा हूँ",
                   "detail": f"{len(targets)} सार्वजनिक पेज"}
            async def read_one(item: dict) -> None:
                try:
                    page = await asyncio.wait_for(read_webpage(item["url"], max_chars=9000), timeout=16)
                    item["page_text"] = page.get("text", "")
                    item["reader"] = page.get("reader", "http")
                    item["title"] = page.get("title") or item["title"]
                except Exception as exc:
                    item["page_error"] = str(exc)[:140]
            await asyncio.gather(*(read_one(item) for item in targets))
            if urls:
                research = targets
            yield {"type": "step", "title": "वेबसाइट पढ़ना पूरा",
                   "detail": f"{sum(bool(x.get('page_text')) for x in targets)} पेज से टेक्स्ट मिला"}

        yield {"type": "step", "title": "जवाब तैयार कर रहा हूँ",
               "detail": "हल्का Python extractive mode · कोई AI मॉडल नहीं"}
        answer = self._make_answer(clean, research)
        mode = "instant-chat" if not self._needs_research(clean) and not urls else (
            "web-extractive" if research else "lightweight-fallback")
        yield {"type": "result", "data": {
            "answer": answer,
            "research": [{k: v for k, v in item.items() if k != "page_text"} for item in research],
            "mode": mode, "suggestions": [], "iterations": 0,
        }}

    def _greeting_reply(self, prompt: str) -> str | None:
        text = re.sub(r"[.!?,\s]+", " ", prompt.casefold()).strip()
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
        found = re.findall(r"https?://[^\s<>\"']+", prompt)
        return list(dict.fromkeys(url.rstrip(".,);]") for url in found))

    def _needs_research(self, prompt: str) -> bool:
        explicit = (r"\b(search|google|browse|web|internet|look up|find sources|research|latest|today|current|"
                    r"news|price|weather|stock|exchange rate|live|recent|update)\b|"
                    r"सर्च|खोजो|ढूँढो|इंटरनेट|वेब पर|ताज़ा|आज की खबर|लेटेस्ट|अभी का भाव|मौसम|रिसर्च|स्रोत|कीमत")
        question = (r"\b(what is|who is|when did|where is|how does|how to|why is|tell me|explain)\b|"
                    r"क्या है|कौन|कब|कहाँ|कितना|कितने|किसने|कैसे|बताओ|जानकारी|समझाओ")
        return bool(re.search(explicit, prompt, re.I) or re.search(question, prompt, re.I))

    def _make_answer(self, prompt: str, results: list[dict]) -> str:
        if not results:
            return ("अभी वेब से परिणाम नहीं मिले। इंटरनेट कनेक्शन जाँचें या वेबसाइट का सीधा लिंक भेजें।")
        terms = {w for w in re.findall(r"[a-zA-Z0-9]{3,}|[\u0900-\u097f]{3,}", prompt.casefold())}
        candidates: list[tuple[int, str]] = []
        for item in results:
            text = (item.get("page_text", "") + " " + item.get("description", "")).strip()
            for sentence in re.split(r"(?<=[.!?।])\s+|(?<=;)\s+", text):
                sentence = re.sub(r"\s+", " ", sentence).strip()
                if len(sentence) < 35:
                    continue
                words = set(re.findall(r"[a-zA-Z0-9]{3,}|[\u0900-\u097f]{3,}", sentence.casefold()))
                score = len(terms & words)
                if score:
                    candidates.append((score, sentence[:550]))
        candidates.sort(key=lambda x: x[0], reverse=True)
        selected: list[str] = []
        for _, sentence in candidates:
            if sentence not in selected:
                selected.append(sentence)
            if len(selected) == 4:
                break
        if not selected:
            selected = [x.get("description", "") for x in results if x.get("description")][:4]
        if not selected:
            selected = [f"{x.get('title', 'वेबसाइट')} — पेज मिला, लेकिन पढ़ने योग्य टेक्स्ट नहीं मिला।"
                        for x in results[:3]]
        return ("वेब पर मिले स्रोतों के आधार पर:\n\n" +
                "\n\n".join(f"• {x}" for x in selected) +
                "\n\nयह वेबसाइटों से निकाली गई जानकारी का संक्षेप है, AI मॉडल द्वारा स्वतंत्र सत्यापन नहीं। "
                "महत्वपूर्ण तथ्यों को नीचे दिए मूल स्रोतों से जाँचें।")
