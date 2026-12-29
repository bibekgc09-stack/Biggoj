import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from backend.workspace_tools import _project_path, workspace_list, workspace_read, workspace_search


class WorkspaceToolTests(unittest.IsolatedAsyncioTestCase):
    async def test_rejects_path_traversal(self):
        with self.assertRaises(ValueError):
            _project_path("demo", "../../outside.py")

    async def test_list_and_read_project_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "demo"
            root.mkdir()
            (root / "app.py").write_text("print('hello')", encoding="utf-8")
            with patch("backend.workspace_tools.WORKSPACE", Path(tmp)):
                listing = await workspace_list({"project": "demo"})
                self.assertEqual(listing["entries"][0]["name"], "app.py")
                read = await workspace_read({"project": "demo", "path": "app.py"})
                self.assertIn("hello", read["content"])

    async def test_search_finds_text(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "demo"
            root.mkdir()
            (root / "app.py").write_text("agent builds workflow", encoding="utf-8")
            with patch("backend.workspace_tools.WORKSPACE", Path(tmp)):
                result = await workspace_search({"project": "demo", "query": "workflow"})
                self.assertEqual(result["matches"][0]["line"], 1)


if __name__ == "__main__":
    unittest.main()
