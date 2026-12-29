"""Safe project-workspace tools for Biggoj coding tasks."""
from __future__ import annotations

import asyncio
import os
import re
from pathlib import Path
from typing import Any

from backend.patch_manager import create_draft

ROOT = Path(__file__).resolve().parents[1]
WORKSPACE = (ROOT / "workspace" / "projects").resolve()
IGNORED = {".git", ".venv", "venv", "__pycache__", "node_modules", ".next", "dist", "build"}
MAX_FILE_BYTES = 300_000


def _project_path(project: str, relative: str = "") -> Path:
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}", project or ""):
        raise ValueError("Project name must use letters, numbers, dot, underscore or hyphen.")
    base = (WORKSPACE / project).resolve()
    if base == WORKSPACE or WORKSPACE not in base.parents:
        raise ValueError("Invalid project path.")
    target = (base / relative).resolve()
    if target != base and base not in target.parents:
        raise ValueError("Path escapes the selected project.")
    return target


async def workspace_list(args: dict[str, Any]) -> dict[str, Any]:
    project = str(args.get("project", "")).strip()
    relative = str(args.get("path", "")).strip()
    try:
        folder = _project_path(project, relative)
        if not folder.exists():
            return {"project": project, "path": relative, "entries": [], "note": "Directory does not exist yet."}
        if not folder.is_dir():
            return {"error": "Requested path is not a directory."}
        entries = []
        for item in sorted(folder.iterdir(), key=lambda p: (not p.is_dir(), p.name.lower())):
            if item.name in IGNORED:
                continue
            entries.append({"name": item.name, "type": "directory" if item.is_dir() else "file"})
            if len(entries) >= 150:
                break
        return {"project": project, "path": relative, "entries": entries}
    except ValueError as exc:
        return {"error": str(exc)}


async def workspace_read(args: dict[str, Any]) -> dict[str, Any]:
    try:
        target = _project_path(str(args.get("project", "")).strip(), str(args.get("path", "")).strip())
        if not target.is_file():
            return {"error": "File does not exist."}
        if target.stat().st_size > MAX_FILE_BYTES:
            return {"error": "File exceeds the 300 KB read limit."}
        return {"path": str(target.relative_to(WORKSPACE)), "content": target.read_text(encoding="utf-8")[:MAX_FILE_BYTES]}
    except (ValueError, UnicodeDecodeError, OSError) as exc:
        return {"error": f"{type(exc).__name__}: {exc}"}


async def workspace_search(args: dict[str, Any]) -> dict[str, Any]:
    project = str(args.get("project", "")).strip()
    query = str(args.get("query", "")).strip()[:200]
    if not query:
        return {"error": "Search query is required."}
    try:
        base = _project_path(project)
        if not base.exists():
            return {"project": project, "matches": [], "note": "Project directory does not exist."}
        matches = []
        for path in base.rglob("*"):
            if any(part in IGNORED for part in path.parts) or not path.is_file():
                continue
            try:
                if path.stat().st_size > MAX_FILE_BYTES:
                    continue
                lines = path.read_text(encoding="utf-8").splitlines()
            except (OSError, UnicodeDecodeError):
                continue
            for number, line in enumerate(lines, 1):
                if query.lower() in line.lower():
                    matches.append({"path": str(path.relative_to(base)), "line": number, "text": line[:500]})
                    if len(matches) >= 100:
                        return {"project": project, "query": query, "matches": matches, "truncated": True}
        return {"project": project, "query": query, "matches": matches}
    except ValueError as exc:
        return {"error": str(exc)}


async def workspace_create_draft(args: dict[str, Any]) -> dict[str, Any]:
    project = str(args.get("project", "")).strip()
    relative = str(args.get("path", "")).strip()
    content = args.get("content")
    if not isinstance(content, str):
        return {"error": "New file content must be text."}
    try:
        target = _project_path(project, relative)
        if target.suffix.lower() not in {".py", ".js", ".ts", ".tsx", ".jsx", ".html", ".css", ".json", ".md", ".yml", ".yaml", ".toml", ".txt"}:
            return {"error": "This file type is not allowed in the project workspace."}
        draft = create_draft(f"{project}/{relative}", content)
        return {"patch_draft": draft, "approval_required": True,
                "note": "Draft only. The file has not been changed; user approval is required to apply it."}
    except (ValueError, OSError) as exc:
        return {"error": f"{type(exc).__name__}: {exc}"}


async def workspace_run_checks(args: dict[str, Any]) -> dict[str, Any]:
    project = str(args.get("project", "")).strip()
    mode = str(args.get("mode", "python"))
    try:
        base = _project_path(project)
        if not base.is_dir():
            return {"error": "Project directory does not exist."}
        if mode == "python":
            command = ["python", "-m", "unittest", "discover", "-v"]
        elif mode == "compile":
            command = ["python", "-m", "compileall", "-q", "."]
        else:
            return {"error": "Only the predefined python and compile checks are allowed."}
        proc = await asyncio.create_subprocess_exec(
            *command, cwd=str(base), stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.STDOUT, env={**os.environ, "PYTHONDONTWRITEBYTECODE": "1"}
        )
        try:
            output, _ = await asyncio.wait_for(proc.communicate(), timeout=90)
        except asyncio.TimeoutError:
            proc.kill()
            await proc.wait()
            return {"error": "Check timed out after 90 seconds."}
        return {"project": project, "command": command, "exit_code": proc.returncode,
                "passed": proc.returncode == 0, "output": output.decode("utf-8", "replace")[-12000:]}
    except (ValueError, OSError) as exc:
        return {"error": f"{type(exc).__name__}: {exc}"}
