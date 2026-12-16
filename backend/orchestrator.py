from __future__ import annotations

import asyncio
import re
import time
from typing import AsyncIterator

import httpx

from backend.llm import generate_response, public_model_status
from backend.research import github_research, web_search

MAX_ITERATIONS = 5
TIMEOUT_SECONDS = 35


class AgentOrchestrator:
    """Simple chat-first assistant with optional local LLM and public web search."""

    async def run(self, prompt: str) -> AsyncIterator[dict]:
        started = time.monotonic()
        yield {
            "type": "step",
            "title": "सवाल समझ रहा हूँ",
            "detail": "Biggoj Python assistant",
        }

        research = []
        if self._needs_research(prompt):
            yield {
                "type": "step",
                "title": "वेब पर खोज रहा हूँ",
                "detail": "Public web search · बिना paid search API key",
            }
            try:
                research = await asyncio.wait_for(web_search(prompt, limit=5), timeout=12)
            except (asyncio.TimeoutError, httpx.HTTPError, ValueError):
                research = []

            if not research and self._needs_github(prompt):
                try:
                    research = await asyncio.wait_for(github_research(prompt), timeout=8)
                except Exception:
                    research = []

            yield {
                "type": "step",
                "title": "वेब खोज पूरी",
                "detail": f"{len(research)} source मिले" if research else
                    "अभी search provider से results नहीं मिले",
            }
        else:
            yield {
                "type": "step",
                "title": "सीधा सवाल",
                "detail": "इस छोटे सवाल के लिए web search जरूरी नहीं",
            }

        tasks = [
            "सवाल और जरूरी संदर्भ पहचानना",
            "उपलब्ध स्रोतों से तथ्य मिलाना",
            "सीधा जवाब तैयार करना",
            "जवाब और स्रोतों की सीमा जाँचना",
        ]
        notes = []
        for index, task in enumerate(tasks[:MAX_ITERATIONS]):
            if time.monotonic() - started > TIMEOUT_SECONDS:
                notes.append("समय सीमा पूरी हुई; बाकी steps रोक दिए।")
                break
            yield {
                "type": "step",
                "title": f"सोचने का चरण {index + 1}/{len(tasks)}",
                "detail": task,
            }
            notes.append(task)

        research_context = "\n".join(
            f"- Title: {item.get('title', '')}\n"
            f"  URL: {item.get('url', '')}\n"
            f"  Snippet: {item.get('description', '')}"
            for item in research
        )
        answer = None
        mode = "rule-based-fallback"
        yield {
            "type": "step",
            "title": "AI जवाब तैयार कर रहा है",
            "detail": f"Optional local model · {public_model_status()['model']}",
        }
        try:
            answer = await asyncio.wait_for(
                generate_response(prompt, research_context),
                timeout=28,
            )
            if answer:
                mode = "ollama"
        except (asyncio.TimeoutError, httpx.HTTPError, ValueError, OSError):
            answer = None

        if not answer:
            answer = self._fallback(prompt, research)

        yield {
            "type": "result",
            "data": {
                "answer": answer,
                "research": research,
                "mode": mode,
                "suggestions": [],
                "iterations": len(notes),
            },
        }

    def _needs_research(self, prompt: str) -> bool:
        if re.search(r"^(hi|hello|hey|नमस्ते|हेलो|धन्यवाद|thanks)\W*$", prompt.strip(), re.I):
            return False
        return bool(
            re.search(
                r"\?|क्या|कौन|कहाँ|कब|क्यों|कैसे|कितना|कितने|खोज|ढूँढ|वेब|इंटरनेट|"
                r"latest|today|current|news|research|compare|तुलना|जानकारी|बताओ|समझाओ|"
                r"price|कीमत|weather|मौसम|website|वेबसाइट|source|स्रोत",
                prompt,
                re.I,
            )
        )

    def _needs_github(self, prompt: str) -> bool:
        return bool(re.search(r"github|repository|repo|open.?source|library|framework|code", prompt, re.I))

    def _fallback(self, prompt: str, research: list[dict]) -> str:
        if research:
            lines = [
                "मुझे वेब से कुछ स्रोत मिले हैं, लेकिन स्थानीय AI मॉडल चालू नहीं है।",
                "नीचे मिले स्रोतों को खोलकर जाँचें; बिना AI विश्लेषण के मैं सटीक निष्कर्ष का दावा नहीं करूँगा।",
                "",
            ]
            lines.extend(
                f"{i}. {item.get('title', 'Source')}\n   {item.get('description', '')}\n   {item.get('url', '')}"
                for i, item in enumerate(research, 1)
            )
            lines += ["", "AI जवाब चालू करने के लिए Ollama और configured model चलाएँ।"]
            return "\n".join(lines)
        return (
            "मैंने आपका सवाल प्राप्त किया, लेकिन अभी स्थानीय AI मॉडल उपलब्ध नहीं है "
            "और वेब खोज से भी भरोसेमंद स्रोत नहीं मिले। इसलिए अनुमान लगाकर जवाब नहीं दूँगा।\n\n"
            "सीधा AI जवाब पाने के लिए Ollama में configured model चालू करें।"
        )
