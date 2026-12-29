import unittest
from backend.tunnel_manager import QuickTunnelManager


class TunnelManagerTests(unittest.TestCase):
    def test_extracts_quick_tunnel_url(self):
        url = QuickTunnelManager.extract_url("INF https://blue-bird.trycloudflare.com")
        self.assertEqual(url, "https://blue-bird.trycloudflare.com")

    def test_no_url_returns_none(self):
        self.assertIsNone(QuickTunnelManager.extract_url("cloudflared starting"))

    def test_rejects_unapproved_public_tunnel(self):
        with self.assertRaises(PermissionError):
            QuickTunnelManager().start(approved=False)


if __name__ == "__main__":
    unittest.main()
