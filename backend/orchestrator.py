from __future__ import annotations

import asyncio
import re
import time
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
        should_browse = bool(urls) or self._needs_research(clean)
        research: list[dict] = []

        if should_browse:
            if urls:
                yield {"type": "step", "title": "आपका लिंक खोल रहा हूँ", "detail": "वेबसाइट का सार्वजनिक पेज पढ़ रहा हूँ"}
                targets = [{"title": urlparse(url).netloc, "url": url,
                            "description": "आपका दिया हुआ लिंक", "source": urlparse(url).netloc}
                           for url in urls[:3]]
            else:
                yield {"type": "step", "title": "सर्च इंजन से खोज रहा हूँ",
                       "detail": "DuckDuckGo, Bing और Wikipedia पर उपलब्ध परिणाम जाँच रहा हूँ"}
                try:
                    research = await asyncio.wait_for(web_search(clean, limit=7), timeout=18)
                except (asyncio.TimeoutError, httpx.HTTPError, ValueError):
                    research = []
                targets = research[:4]

            if targets:
                yield {"type": "step", "title": "वेबसाइटें पढ़ रहा हूँ",
                       "detail": f"{len(targets)} सार्वजनिक पेज खोलने की कोशिश"}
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
                read_count = sum(bool(x.get("page_text")) for x in targets)
                yield {"type": "step", "title": "वेबसाइट पढ़ना पूरा",
                       "detail": f"{read_count} पेज से टेक्स्ट मिला"}

        yield {"type": "step", "title": "जानकारी से जवाब बना रहा हूँ",
               "detail": "हल्का extractive mode · कोई भारी AI मॉडल नहीं"}
        answer = self._make_answer(clean, research)
        mode = "web-extractive" if research else "lightweight-fallback"
        yield {"type": "result", "data": {
            "answer": answer,
            "research": [{k: v for k, v in item.items() if k != "page_text"} for item in research],
            "mode": mode, "suggestions": [], "iterations": 0,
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
        found = re.findall(r"https?://[^\\s<>\\\"']+", prompt)
        return list(dict.fromkeys(url.rstrip(".,);]") for url in found))

    def _needs_research(self, prompt: str) -> bool:
        p = prompt.casefold().strip()
        explicit = r"\\b(search|google|browse|web|internet|look up|find sources|research|latest|today|current|news|price|weather|stock|exchange rate|live|recent|update)\\b|सर्च|खोजो|ढूँढो|इंटरनेट|वेब पर|ताज़ा|आज की खबर|लेटेस्ट|अभी का भाव|मौसम|रिसर्च|स्रोत|कीमत"
        question = r"\\b(what is|who is|when did|where is|how does|how to|why is)\\b|क्या है|कौन है|कब हुआ|कहाँ है|कैसे काम|कैसे करें|क्यों होता"
        return bool(re.search(explicit, p, re.I) or re.search(question, p, re.I))

    def _make_answer(self, prompt: str, results: list[dict]) -> str:
        if not results:
            return ("इस सवाल के लिए अभी वेब से भरोसेमंद परिणाम नहीं मिल पाए। "
                    "इंटरनेट कनेक्शन जाँचकर फिर कोशिश करें या वेबसाइट का सीधा लिंक भेजें।")
        terms = {w for w in re.findall(r"[a-zA-Z0-9]{3,}|[\\u0900-\\u097f]{3,}", prompt.casefold())}
        candidates: list[tuple[int, str]] = []
        for item in results:
            snippet = item.get("description", "")
            page = item.get("page_text", "")
            text = (page + " " + snippet).strip()
            sentences = re.split(r"(?<=[.!?।])\\s+|(?<=;)\\s+", text)
            for sentence in sentences:
                sentence = re.sub(r"\\s+", " ", sentence).strip()
                if len(sentence) < 45:
                    continue
                words = set(re.findall(r"[a-zA-Z0-9]{3,}|[\\u0900-\\u097f]{3,}", sentence.casefold()))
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
            selected = [x.get("description", "") for x in results if x.get("description")]
            selected = [x for x in selected if x][:4]
        if not selected:
            selected = [f"{x.get('title', 'वेबसाइट')} — पेज मिला, लेकिन पढ़ने योग्य टेक्स्ट नहीं मिला।"
                        for x in results[:3]]
        return ("वेब पर मिले स्रोतों के आधार पर:\\n\\n" +
                "\\n\\n".join(f"• {x}" for x in selected) +
                "\\n\\nयह जवाब वेबसाइटों से निकाली गई जानकारी का संक्षेप है, AI मॉडल द्वारा स्वतंत्र सत्यापन नहीं। "
                "नीचे मूल स्रोत खोलकर महत्वपूर्ण तथ्य जाँचें।")
