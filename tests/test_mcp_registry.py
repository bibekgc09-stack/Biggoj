import json
import unittest

from backend.mcp_registry import MCPConfigError, _tool_name, load_mcp_config


class MCPConfigTests(unittest.TestCase):
    def test_empty_config_is_disabled(self):
        self.assertEqual(load_mcp_config(""), [])

    def test_loads_streamable_http_server_and_read_only_allowlist(self):
        config = load_mcp_config(json.dumps([{
            "id": "docs",
            "url": "https://mcp.example.com/mcp",
            "headers_env": {"Authorization": "DOCS_MCP_TOKEN"},
            "read_only_tools": ["search_docs"],
        }]))
        self.assertEqual(config[0]["id"], "docs")
        self.assertEqual(config[0]["read_only_tools"], {"search_docs"})
        self.assertEqual(config[0]["headers_env"]["Authorization"], "DOCS_MCP_TOKEN")

    def test_rejects_non_local_plain_http(self):
        with self.assertRaises(MCPConfigError):
            load_mcp_config('[{"id":"unsafe","url":"http://example.com/mcp"}]')

    def test_rejects_credentials_embedded_in_url(self):
        with self.assertRaises(MCPConfigError):
            load_mcp_config('[{"id":"unsafe","url":"https://user:pass@example.com/mcp"}]')

    def test_rejects_duplicate_ids(self):
        with self.assertRaises(MCPConfigError):
            load_mcp_config('[{"id":"same","url":"https://a.example/mcp"},{"id":"same","url":"https://b.example/mcp"}]')

    def test_names_are_namespaced_and_sanitized(self):
        self.assertEqual(_tool_name("docs", "search docs!"), "mcp_docs_search_docs_")


if __name__ == "__main__":
    unittest.main()
