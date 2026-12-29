import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch, AsyncMock

from backend.workspace_tools import workspace_import_github, workspace_git_status


class WorkspaceImportTests(unittest.IsolatedAsyncioTestCase):
    async def test_rejects_non_github_url(self):
        result = await workspace_import_github({"project": "demo", "repository": "https://example.com/a/b"})
        self.assertIn("error", result)

    async def test_rejects_url_credentials(self):
        result = await workspace_import_github({"project": "demo", "repository": "https://user:pass@github.com/a/b"})
        self.assertIn("error", result)

    async def test_rejects_bad_repository_path(self):
        result = await workspace_import_github({"project": "demo", "repository": "https://github.com/a"})
        self.assertIn("error", result)

    async def test_refuses_to_overwrite_existing_project(self):
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "demo").mkdir()
            with patch("backend.workspace_tools.WORKSPACE", Path(tmp)):
                result = await workspace_import_github({"project": "demo", "repository": "https://github.com/a/b"})
        self.assertIn("already exists", result["error"])

    async def test_git_status_requires_git_repository(self):
        with tempfile.TemporaryDirectory() as tmp:
            (Path(tmp) / "demo").mkdir()
            with patch("backend.workspace_tools.WORKSPACE", Path(tmp)):
                result = await workspace_git_status({"project": "demo"})
        self.assertIn("not a Git repository", result["error"])


if __name__ == "__main__":
    unittest.main()
