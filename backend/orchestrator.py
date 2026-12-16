from __future__ import annotations
import asyncio, re, time
from typing import AsyncIterator
from backend.research import github_research, auto_web_research
MAX_ITERATIONS = 5
TIMEOUT_SECONDS = 35
class AgentOrchestrator:
    """Transparent deterministic starter; connect an LLM provider in a later phase."""
    async def run(self, prompt: str) -> AsyncIterator[dict]:
        started = time.monotonic()
        yield {"type":"step","title":"Task समझा गया","detail":f"{len(prompt)} characters · local starter mode"}
        tasks = self._plan(prompt)
        yield {"type":"step","title":"Plan तैयार","detail":f"{len(tasks)} bounded steps"}
        research = []
        web_results = []
        yield {"type":"step","title":"Auto web research (auto Q&A)","detail":"हर prompt पर हल्की web search, बिना local LLM"}
        try: web_results = await asyncio.wait_for(auto_web_research(prompt), timeout=20)
        except Exception: web_results = []
        yield {"type":"step","title":"Web research shortlist","detail":f"{len(web_results)} relevant web results found"}
        if self._needs_research(prompt):
            yield {"type":"step","title":"Open-source research","detail":"GitHub public repository search"}
            try: research = await asyncio.wait_for(github_research(prompt), timeout=12)
            except Exception: research = []
            yield {"type":"step","title":"Research shortlist","detail":f"{len(research)} relevant repositories found"}
        else:
            yield {"type":"step","title":"GitHub research skipped","detail":"Keyword-triggered GitHub lookup इस task के लिए जरूरी नहीं समझा गया"}
        notes = []
        for index, task in enumerate(tasks[:MAX_ITERATIONS]):
            if time.monotonic() - started > TIMEOUT_SECONDS:
                notes.append("Time budget reached; remaining steps stopped."); break
            yield {"type":"step","title":f"Iteration {index+1}/{min(MAX_ITERATIONS,len(tasks))}","detail":task}
            notes.append(f"Check: {task} — included in proposed plan.")
            await asyncio.sleep(0)
        answer = self._compose(prompt,tasks,research,notes,web_results)
        yield {"type":"result","data":{"answer":answer,"research":research,"web_research":web_results,"suggestions":["Ollama/local model provider जोड़ें ताकि वास्तविक reasoning और code generation हो।","Generated patch को review और tests के बाद ही apply करें।","GitHub/MCP write actions को explicit approval के पीछे रखें।"],"iterations":min(MAX_ITERATIONS,len(tasks))}}
    def _plan(self,prompt):
        tasks=["Requirement और success criteria पहचानना","मौजूदा project structure तथा constraints जाँचना","छोटा implementation plan और आवश्यक files तय करना","Security, correctness और edge cases review करना","Tests/verification checklist तैयार करना"]
        if re.search(r"research|खोज|ढूँढ|compare|तुलना|open.?source",prompt,re.I): tasks[1]="Relevant public sources और open-source implementations खोजना"
        if re.search(r"bug|error|fix|ठीक|समस्या",prompt,re.I): tasks[2]="Bug reproduce करने की strategy और minimal fix प्रस्तावित करना"
        return tasks
    def _needs_research(self,prompt):
        return bool(re.search(r"research|खोज|ढूँढ|open.?source|library|framework|latest|तुलना",prompt,re.I))
    def _compose(self,prompt,tasks,research,notes,web_results=None):
        lines=["Biggoj Starter Agent ने task process किया।","","महत्वपूर्ण: यह deterministic starter है, अभी LLM आधारित autonomous coder नहीं।","","आपका task:",prompt,"","Execution plan:"]
        lines += [f"{i}. {x}" for i,x in enumerate(tasks,1)]
        lines += ["","Self-review / checks:"] + [f"• {x}" for x in notes]
        if web_results: lines += ["","Web research (auto Q&A):"] + [f"• {x['title']} — {x['url']}" for x in web_results]
        if research: lines += ["","GitHub research shortlist:"] + [f"• {x['title']} — {x['url']}" for x in research]
        lines += ["","Code changes: अभी कोई project file अपने-आप overwrite नहीं की गई। पहले patch draft, review और tests का approval flow जोड़ना सुरक्षित रहेगा।"]
        return "\n".join(lines)
