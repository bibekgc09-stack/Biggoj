from __future__ import annotations
import difflib, json, uuid
from pathlib import Path
from datetime import datetime, timezone

ROOT=Path(__file__).resolve().parents[1]
WORKSPACE=(ROOT/"workspace"/"projects").resolve()
DRAFTS=(ROOT/"data"/"patches").resolve()
ALLOWED={".py",".js",".ts",".tsx",".jsx",".html",".css",".json",".md",".yml",".yaml",".toml",".txt"}

def _target(relative_path: str) -> Path:
    candidate=(WORKSPACE/relative_path).resolve()
    if candidate==WORKSPACE or WORKSPACE not in candidate.parents:
        raise ValueError("Path workspace के बाहर नहीं जा सकता।")
    if candidate.suffix.lower() not in ALLOWED:
        raise ValueError("इस file type को बदलने की अनुमति नहीं है।")
    return candidate

def create_draft(relative_path: str, new_content: str) -> dict:
    if len(new_content)>500_000:
        raise ValueError("Patch content बहुत बड़ा है (500 KB limit).")
    target=_target(relative_path)
    old=target.read_text(encoding="utf-8") if target.exists() else ""
    diff="".join(difflib.unified_diff(old.splitlines(True),new_content.splitlines(True),fromfile="current/"+relative_path,tofile="proposed/"+relative_path))
    draft_id=uuid.uuid4().hex[:12]
    DRAFTS.mkdir(parents=True,exist_ok=True)
    payload={"id":draft_id,"path":relative_path,"content":new_content,"diff":diff,"created_at":datetime.now(timezone.utc).isoformat(),"status":"pending"}
    (DRAFTS/f"{draft_id}.json").write_text(json.dumps(payload,ensure_ascii=False),encoding="utf-8")
    return {"id":draft_id,"path":relative_path,"diff":diff,"status":"pending"}

def apply_draft(draft_id: str, approved: bool) -> dict:
    if not approved:
        raise PermissionError("Apply के लिए explicit approved=true जरूरी है।")
    if not draft_id.isalnum() or len(draft_id)!=12:
        raise ValueError("Invalid draft id.")
    draft_file=DRAFTS/f"{draft_id}.json"
    if not draft_file.exists():
        raise FileNotFoundError("Patch draft नहीं मिला।")
    payload=json.loads(draft_file.read_text(encoding="utf-8"))
    if payload.get("status")!="pending":
        raise ValueError("यह draft पहले ही process हो चुका है।")
    target=_target(payload["path"])
    target.parent.mkdir(parents=True,exist_ok=True)
    backup=None
    if target.exists():
        backup=target.with_suffix(target.suffix+".biggoj.bak")
        backup.write_text(target.read_text(encoding="utf-8"),encoding="utf-8")
    temp=target.with_suffix(target.suffix+".biggoj.tmp")
    temp.write_text(payload["content"],encoding="utf-8")
    temp.replace(target)
    payload["status"]="applied"
    draft_file.write_text(json.dumps(payload,ensure_ascii=False),encoding="utf-8")
    return {"status":"applied","path":str(target.relative_to(WORKSPACE)),"backup":str(backup.relative_to(WORKSPACE)) if backup else None}
