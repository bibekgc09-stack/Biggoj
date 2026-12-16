from __future__ import annotations

import asyncio
import re
import time
from typing import AsyncIterator

import httpx

from backend.llm import generate_response, public_model_status
from backend.research import github_research

MAX_ITERATIONS = 5
TIMEOUT_SECONDS = 35


class AgentOrchestrator:
    """Bounded agent loop with optional local Ollama intelligence."""

    async def run(self, prompt: str) -> AsyncIterator[dict]:
        started = time.monotonic()
        yield {
            "type": "step",
            "title": "Task समझा गया",
            "detail": f"{len(prompt)} characters · Biggoj agent",
        }
        tasks = self._plan(prompt)
        yield {
            "type": "step",
            "title": "Plan तैयार",
            "detail": f"{len(tasks)} bounded steps",
        }

        research = []
        if self._needs_research(prompt):
            yield {
                "type": "step",
                "title": "Open-source research",
                "detail": "GitHub public repository search",
            }
            try:
                research = await asyncio.wait_for(github_research(prompt), timeout=12)
            except Exception:
                research = []
            yield {
                "type": "step",
                "title": "Research shortlist",
                "detail": f"{len(research)} relevant repositories found",
            }
        else:
            yield {
                "type": "step",
                "title": "Research skipped",
                "detail": "इस task के लिए external lookup जरूरी नहीं समझा गया",
            }

        notes = []
        for index, task in enumerate(tasks[:MAX_ITERATIONS]):
            if time.monotonic() - started > TIMEOUT_SECONDS:
                notes.append("Time budget reached; remaining steps stopped.")
                break
            yield {
                "type": "step",
                "title": f"Iteration {index + 1}/{min(MAX_ITERATIONS, len(tasks))}",
                "detail": task,
            }
            notes.append(f"Check: {task} — included in proposed plan.")

        research_context = "\n".join(
            f"- {item.get('title')}: {item.get('description', '')} "
            f"URL: {item.get('url', '')} Stars: {item.get('stars', 0)}"
            for item in research
        )
        answer = None
        mode = "rule-based-fallback"
        yield {
            "type": "step",
            "title": "Local AI model",
            "detail": (
                f"Connecting to Ollama · {public_model_status()['model']}"
            ),
        }
        try:
            answer = await asyncio.wait_for(
                generate_response(prompt, research_context),
                timeout=28,
            )
            if answer:
                mode = "ollama"
                yield {
                    "type": "step",
                    "title": "AI response तैयार",
                    "detail": "Local Ollama model ने जवाब generate किया",
                }
        except (asyncio.TimeoutError, httpx.HTTPError, ValueError, OSError):
            answer = None

        if not answer:
            yield {
                "type": "step",
                "title": "Local model unavailable",
                "detail": "Ollama चालू नहीं है; transparent rule-based fallback इस्तेमाल हुआ",
            }
            answer = self._compose(prompt, tasks, research, notes)

        yield {
            "type": "result",
            "data": {
                "answer": answer,
                "research": research,
                "mode": mode,
                "suggestions": [
                    "Ollama में configured छोटा coder model install करें।",
                    "Generated code को review और tests के बाद ही apply करें।",
                    "GitHub/MCP write actions को explicit approval के पीछे रखें।",
                ],
                "iterations": min(MAX_ITERATIONS, len(tasks)),
            },
        }

    def _plan(self, prompt: str) -> list[str]:
        tasks = [
            "Requirement और success criteria पहचानना",
            "मौजूदा project structure तथा constraints जाँचना",
            "छोटा implementation plan और आवश्यक files तय करना",
            "Security, correctness और edge cases review करना",
            "Tests/verification checklist तैयार करना",
        ]
        if re.search(
            r"research|खोज|ढूँढ|compare|तुलना|open.?source", prompt, re.I
        ):
            tasks[1] = "Relevant public sources और open-source implementations खोजना"
        if re.search(r"bug|error|fix|ठीक|समस्या", prompt, re.I):
            tasks[2] = "Bug reproduce करने की strategy और minimal fix प्रस्तावित करना"
        return tasks

    def _needs_research(self, prompt: str) -> bool:
        return bool(
            re.search(
                r"research|खोज|ढूँढ|open.?source|library|framework|latest|तुलना",
                prompt,
                re.I,
            )
        )

    def _compose(
        self, prompt: str, tasks: list[str], research: list[dict], notes: list[str]
    ) -> str:
        lines = [
            "Biggoj Starter Agent ने task process किया।",
            "",
            "महत्वपूर्ण: Local Ollama model उपलब्ध नहीं था, इसलिए यह rule-based fallback है।",
            "",
            "आपका task:",
            prompt,
            "",
            "Execution plan:",
        ]
        lines += [f"{i}. {item}" for i, item in enumerate(tasks, 1)]
        lines += ["", "Self-review / checks:"]
        lines += [f"• {item}" for item in notes]
        if research:
            lines += ["", "GitHub research shortlist:"]
            lines += [
                f"• {item['title']} — {item['url']}" for item in research
            ]
        lines += [
            "",
            "Code changes: कोई project file अपने-आप overwrite नहीं की गई। "
            "पहले patch draft, review और tests का approval flow जरूरी है।",
            "",
            "AI चालू करने के लिए Ollama install करके configured model pull करें।",
        ]
        return "\n".join(lines)
