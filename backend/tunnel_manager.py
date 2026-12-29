"""Explicitly approved Cloudflare Quick Tunnel manager for local development."""
from __future__ import annotations

import os
import re
import shutil
import subprocess
import threading
import time
from pathlib import Path
from typing import Any

LOG_PATH = Path(os.getenv("BIGGOJ_TUNNEL_LOG", "/tmp/biggoj-cloudflared.log"))
_URL = re.compile(r"https://[a-z0-9-]+\.trycloudflare\.com", re.IGNORECASE)


class QuickTunnelManager:
    def __init__(self) -> None:
        self._process: subprocess.Popen | None = None
        self._url: str | None = None
        self._lock = threading.Lock()

    @staticmethod
    def extract_url(text: str) -> str | None:
        match = _URL.search(text or "")
        return match.group(0) if match else None

    def status(self) -> dict[str, Any]:
        with self._lock:
            running = self._process is not None and self._process.poll() is None
            if not running:
                self._process = None
                self._url = None
            return {"running": running, "url": self._url}

    def start(self, *, approved: bool) -> dict[str, Any]:
        if not approved:
            raise PermissionError("A public tunnel exposes the app to the internet; explicit approval is required.")
        if os.getenv("BIGGOJ_ENABLE_PUBLIC_TUNNEL", "").lower() not in {"1", "true", "yes"}:
            raise PermissionError("Public tunnel is disabled. Set BIGGOJ_ENABLE_PUBLIC_TUNNEL=true on the backend to enable it.")
        binary = shutil.which("cloudflared")
        if not binary:
            raise RuntimeError("cloudflared is not installed on the Biggoj server.")
        with self._lock:
            if self._process is not None and self._process.poll() is None:
                return {"running": True, "url": self._url, "already_running": True}
            LOG_PATH.parent.mkdir(parents=True, exist_ok=True)
            log = LOG_PATH.open("w", encoding="utf-8")
            self._process = subprocess.Popen(
                [binary, "tunnel", "--url", "http://127.0.0.1:8000", "--no-autoupdate"],
                stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT,
                close_fds=True, start_new_session=True,
            )
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            if self._process.poll() is not None:
                output = LOG_PATH.read_text(encoding="utf-8", errors="replace")[-3000:]
                raise RuntimeError("cloudflared exited before creating a tunnel: " + output)
            try:
                output = LOG_PATH.read_text(encoding="utf-8", errors="replace")
            except OSError:
                output = ""
            url = self.extract_url(output)
            if url:
                with self._lock:
                    self._url = url
                return {"running": True, "url": url, "public": True,
                        "warning": "Anyone with this link may reach the exposed app. Stop the tunnel when finished."}
            time.sleep(0.5)
        self.stop()
        raise TimeoutError("cloudflared did not provide a public URL within 20 seconds.")

    def stop(self) -> dict[str, Any]:
        with self._lock:
            process = self._process
            self._process = None
            self._url = None
        if process is not None and process.poll() is None:
            process.terminate()
            try:
                process.wait(timeout=8)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=3)
        return {"running": False, "stopped": process is not None}


quick_tunnel = QuickTunnelManager()
